package com.bazaarcompare.ui;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Asynchronously downloads, caches, and scales 48x48 product thumbnails for Swing tables.
 * Decodes PNG/JPEG/GIF natively via ImageIO, converts WebP images via Python Pillow when available,
 * and persists decoded PNG snapshots permanently to disk under {@code image_cache/}.
 */
public final class ProductImageLoader {

    public static final int THUMB_SIZE = 48;
    private static final int INNER_SIZE = 44;
    private static final int MAX_CACHE_ENTRIES = 400;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final String DEFAULT_CACHE_DIR = "image_cache";
    private static final String TEMP_FILE_PREFIX = ".tmp-";
    private static final String USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36";

    private final Path cacheDir;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ExecutorService executor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "bazaar-img-loader");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<String, ImageIcon> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ImageIcon> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();
    private final Set<String> failedUrls = ConcurrentHashMap.newKeySet();
    private final ImageIcon placeholderIcon = createPlaceholderIcon();
    private long cacheGeneration = 0L;

    /**
     * Creates an image loader backed by the persistent {@code image_cache/} directory.
     */
    public ProductImageLoader() {
        this(Path.of(DEFAULT_CACHE_DIR));
    }

    /**
     * Creates an image loader backed by the given persistent disk cache directory.
     */
    public ProductImageLoader(Path cacheDir) {
        this.cacheDir = Objects.requireNonNull(cacheDir, "cacheDir").toAbsolutePath().normalize();
        initializeCacheDir();
    }

    public Path getCacheDir() {
        return cacheDir;
    }

    public synchronized int getCachedFileCount() {
        if (!Files.isDirectory(cacheDir)) {
            return 0;
        }
        try (Stream<Path> entries = Files.list(cacheDir)) {
            return (int) entries
                    .filter(Files::isRegularFile)
                    .filter(p -> !isTempFile(p) && !".cache_date".equals(p.getFileName().toString()))
                    .count();
        } catch (IOException e) {
            return 0;
        }
    }

    /**
     * Deletes all cached PNG image files and temporary files in {@code cacheDir},
     * clears in-memory caches, and returns the count of deleted cached image files.
     */
    public synchronized int clearCache() {
        cacheGeneration++;
        int removed = 0;
        if (Files.isDirectory(cacheDir)) {
            try (Stream<Path> entries = Files.list(cacheDir)) {
                for (Path entry : entries.toList()) {
                    if (!Files.isRegularFile(entry)) {
                        continue;
                    }
                    if (isTempFile(entry)) {
                        Files.deleteIfExists(entry);
                    } else if (entry.getFileName().toString().endsWith(".png")) {
                        if (Files.deleteIfExists(entry)) {
                            removed++;
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }
        cache.clear();
        failedUrls.clear();
        return removed;
    }

    public ImageIcon getPlaceholderIcon() {
        return placeholderIcon;
    }

    /**
     * Returns a cached 48x48 thumbnail immediately if available (memory or disk cache),
     * or returns a placeholder and fetches/decodes the image asynchronously before invoking
     * {@code onLoaded} on the EDT.
     */
    public ImageIcon getThumbnail(String imageUrl, Runnable onLoaded) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return placeholderIcon;
        }
        String trimmed = imageUrl.trim();
        ImageIcon resolved = resolveFromCacheOrDisk(trimmed);
        if (resolved != null) {
            return resolved;
        }
        if (failedUrls.contains(trimmed)) {
            return placeholderIcon;
        }
        if (inFlight.add(trimmed)) {
            executor.submit(() -> fetchAndCache(trimmed, onLoaded));
        }
        return placeholderIcon;
    }

    /**
     * Synchronously resolves a thumbnail from memory cache, disk cache, or network download.
     * Intended for deterministic tests.
     */
    public ImageIcon loadBlockingForTest(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return placeholderIcon;
        }
        String trimmed = imageUrl.trim();
        ImageIcon resolved = resolveFromCacheOrDisk(trimmed);
        if (resolved != null) {
            return resolved;
        }
        if (failedUrls.contains(trimmed)) {
            return placeholderIcon;
        }
        ImageIcon loaded = downloadAndCacheToDisk(trimmed);
        if (loaded != null) {
            return loaded;
        }
        recordFailure(trimmed);
        return placeholderIcon;
    }

    private ImageIcon resolveFromCacheOrDisk(String trimmedUrl) {
        ImageIcon cached = cache.get(trimmedUrl);
        if (cached != null) {
            return cached;
        }
        if (failedUrls.contains(trimmedUrl)) {
            return null;
        }
        ImageIcon fromDisk = loadFromDiskCache(trimmedUrl);
        if (fromDisk != null) {
            cache.put(trimmedUrl, fromDisk);
        }
        return fromDisk;
    }

    private void fetchAndCache(String imageUrl, Runnable onLoaded) {
        long generation = getCacheGeneration();
        try {
            ImageIcon cached = resolveFromCacheOrDisk(imageUrl);
            if (cached != null) {
                if (onLoaded != null) {
                    SwingUtilities.invokeLater(onLoaded);
                }
                return;
            }

            ImageIcon loaded = downloadAndCacheToDisk(imageUrl, generation);
            if (loaded != null) {
                if (onLoaded != null) {
                    SwingUtilities.invokeLater(onLoaded);
                }
            } else if (generation == getCacheGeneration()) {
                recordFailure(imageUrl);
            }
        } catch (Exception ignored) {
            if (generation == getCacheGeneration()) {
                recordFailure(imageUrl);
            }
        } finally {
            inFlight.remove(imageUrl);
        }
    }

    private void recordFailure(String imageUrl) {
        if (failedUrls.size() > 500) {
            failedUrls.clear();
        }
        failedUrls.add(imageUrl);
    }

    private ImageIcon downloadAndCacheToDisk(String imageUrl) {
        return downloadAndCacheToDisk(imageUrl, getCacheGeneration());
    }

    private ImageIcon downloadAndCacheToDisk(String imageUrl, long generation) {
        BufferedImage thumbnail = downloadThumbnailImage(imageUrl);
        if (thumbnail == null) {
            return null;
        }
        ImageIcon icon = new ImageIcon(thumbnail);
        byte[] pngBytes = null;
        try {
            pngBytes = encodePng(thumbnail);
        } catch (IOException ignored) {
        }
        return storeLoadedThumbnail(imageUrl, icon, pngBytes, generation) ? icon : null;
    }

    private synchronized long getCacheGeneration() {
        return cacheGeneration;
    }

    private synchronized boolean storeLoadedThumbnail(
            String imageUrl, ImageIcon icon, byte[] pngBytes, long expectedGeneration) {
        if (expectedGeneration != cacheGeneration) {
            return false;
        }
        cache.put(imageUrl, icon);
        if (pngBytes != null) {
            writeToDiskCache(imageUrl, pngBytes);
        }
        return true;
    }

    private BufferedImage downloadThumbnailImage(String imageUrl) {
        try {
            URI uri = URI.create(imageUrl);
            String scheme = uri.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                return null;
            }
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "image/png,image/jpeg,image/webp,image/*;q=0.8")
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                return null;
            }
            byte[] bytes = response.body();
            if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
                return null;
            }
            BufferedImage decoded = decodeImageBytes(bytes);
            if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                return null;
            }
            return scaleToThumbnail(decoded);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private synchronized void initializeCacheDir() {
        try {
            Files.createDirectories(cacheDir);
            try (Stream<Path> entries = Files.list(cacheDir)) {
                for (Path entry : entries.toList()) {
                    if (Files.isRegularFile(entry) && isTempFile(entry)) {
                        Files.deleteIfExists(entry);
                    }
                }
            }
        } catch (IOException ignored) {
        }
    }

    private synchronized ImageIcon loadFromDiskCache(String imageUrl) {
        Path cacheFile = cacheDir.resolve(cacheFileName(imageUrl));
        if (!Files.isRegularFile(cacheFile)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(cacheFile);
            if (bytes.length == 0) {
                Files.deleteIfExists(cacheFile);
                return null;
            }
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) {
                Files.deleteIfExists(cacheFile);
                return null;
            }
            BufferedImage ready = (img.getWidth() == THUMB_SIZE && img.getHeight() == THUMB_SIZE)
                    ? img
                    : scaleToThumbnail(img);
            return new ImageIcon(ready);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeToDiskCache(String imageUrl, byte[] pngBytes) {
        Path tempFile = null;
        try {
            Files.createDirectories(cacheDir);
            Path target = cacheDir.resolve(cacheFileName(imageUrl));
            tempFile = Files.createTempFile(cacheDir, TEMP_FILE_PREFIX, ".part");
            Files.write(tempFile, pngBytes);
            try {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignoredCleanup) {
                }
            }
        }
    }

    private static boolean isTempFile(Path path) {
        return path.getFileName().toString().startsWith(TEMP_FILE_PREFIX);
    }

    private static String cacheFileName(String imageUrl) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(imageUrl.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2 + 4);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            hex.append(".png");
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static byte[] encodePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", baos)) {
            throw new IOException("No PNG ImageWriter available");
        }
        return baos.toByteArray();
    }

    static BufferedImage decodeImageBytes(byte[] bytes) throws IOException {
        if (!isWebp(bytes)) {
            BufferedImage nativeImg = ImageIO.read(new ByteArrayInputStream(bytes));
            if (nativeImg != null) {
                return nativeImg;
            }
        }
        return decodeWebpViaPython(bytes);
    }

    private static boolean isWebp(byte[] bytes) {
        return bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    private static BufferedImage decodeWebpViaPython(byte[] webpBytes) {
        Process process = null;
        try {
            process = new ProcessBuilder(
                    "python3", "-c",
                    "import sys; from PIL import Image; "
                            + "Image.open(sys.stdin.buffer).convert('RGBA').save(sys.stdout.buffer, format='PNG')")
                    .start();

            final Process proc = process;
            CompletableFuture<Void> stdinWriter = CompletableFuture.runAsync(() -> {
                try (OutputStream out = proc.getOutputStream()) {
                    out.write(webpBytes);
                    out.flush();
                } catch (IOException ignored) {
                }
            });

            byte[] pngBytes = process.getInputStream().readAllBytes();
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            stdinWriter.join();
            if (!finished || process.exitValue() != 0 || pngBytes.length == 0) {
                return null;
            }
            return ImageIO.read(new ByteArrayInputStream(pngBytes));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private static BufferedImage scaleToThumbnail(BufferedImage src) {
        BufferedImage current = src;
        // Progressive downscale improves clarity for high-res product images (e.g. 1320x1320).
        while (current.getWidth() > THUMB_SIZE * 3 && current.getHeight() > THUMB_SIZE * 3) {
            int nextW = Math.max(THUMB_SIZE * 2, current.getWidth() / 2);
            int nextH = Math.max(THUMB_SIZE * 2, current.getHeight() / 2);
            current = drawScaled(current, nextW, nextH);
        }

        double scale = Math.min((double) INNER_SIZE / current.getWidth(), (double) INNER_SIZE / current.getHeight());
        int drawW = Math.max(1, (int) Math.round(current.getWidth() * scale));
        int drawH = Math.max(1, (int) Math.round(current.getHeight() * scale));

        BufferedImage canvas = new BufferedImage(THUMB_SIZE, THUMB_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int x = (THUMB_SIZE - drawW) / 2;
        int y = (THUMB_SIZE - drawH) / 2;
        g.drawImage(current, x, y, drawW, drawH, null);
        g.dispose();
        return canvas;
    }

    private static BufferedImage drawScaled(BufferedImage src, int width, int height) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, width, height, null);
        g.dispose();
        return out;
    }

    private static ImageIcon createPlaceholderIcon() {
        BufferedImage img = new BufferedImage(THUMB_SIZE, THUMB_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x1E, 0x29, 0x3B));
        g.fillRoundRect(4, 4, THUMB_SIZE - 8, THUMB_SIZE - 8, 8, 8);
        g.setColor(new Color(0x33, 0x41, 0x55));
        g.setStroke(new BasicStroke(1.2f));
        g.drawRoundRect(4, 4, THUMB_SIZE - 8, THUMB_SIZE - 8, 8, 8);
        // Simple image frame glyph
        g.setColor(new Color(0x94, 0xA3, 0xB8));
        g.drawRect(14, 15, 20, 17);
        g.fillOval(17, 18, 4, 4);
        g.drawPolyline(new int[]{16, 22, 26, 30, 33}, new int[]{30, 23, 27, 22, 30}, 5);
        g.dispose();
        return new ImageIcon(img);
    }
}
