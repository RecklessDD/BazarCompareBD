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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Asynchronously downloads, caches, and scales multi-size product thumbnails for Swing UI.
 * Supports PNG/JPEG/GIF natively via ImageIO and WebP via Python Pillow when available,
 * with ThreadLocal SHA-256 disk caching, 90s failure cooldown, redirect handling, and
 * coalesced in-flight callbacks.
 */
public final class ProductImageLoader {

    public static final int THUMB_SIZE = 48;
    private static final int INNER_SIZE = 44;
    private static final int MAX_CACHE_ENTRIES = 600;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 4;
    private static final long FAILURE_COOLDOWN_MS = 90_000L;
    private static final int MAX_FAILED_ENTRIES = 512;
    private static final String DEFAULT_CACHE_DIR = "image_cache";
    private static final String TEMP_FILE_PREFIX = ".tmp-";
    private static final String USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36";

    private static final ThreadLocal<MessageDigest> SHA256_LOCAL = ThreadLocal.withInitial(() -> {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    });

    private final Path cacheDir;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER)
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

    private final ConcurrentHashMap<String, List<Runnable>> inFlightCallbacks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> failedUrls = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, ImageIcon> placeholderIcons = new ConcurrentHashMap<>();
    private final ImageIcon defaultPlaceholderIcon;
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
        this.defaultPlaceholderIcon = createPlaceholderIcon(THUMB_SIZE);
        this.placeholderIcons.put(THUMB_SIZE, this.defaultPlaceholderIcon);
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
        return defaultPlaceholderIcon;
    }

    public ImageIcon getPlaceholderIcon(int targetSizePx) {
        int size = normalizeTargetSize(targetSizePx);
        return placeholderIcons.computeIfAbsent(size, ProductImageLoader::createPlaceholderIcon);
    }

    /**
     * Returns a cached 48x48 thumbnail immediately if available (memory or disk cache),
     * or returns a placeholder and fetches/decodes the image asynchronously before invoking
     * {@code onLoaded} on the EDT.
     */
    public ImageIcon getThumbnail(String imageUrl, Runnable onLoaded) {
        return getThumbnail(imageUrl, THUMB_SIZE, onLoaded);
    }

    /**
     * Returns a cached {@code targetSizePx x targetSizePx} thumbnail immediately if available,
     * or returns a matching placeholder and fetches/decodes asynchronously, coalescing all
     * waiting callbacks for the same URL and size.
     */
    public ImageIcon getThumbnail(String imageUrl, int targetSizePx, Runnable onLoaded) {
        int size = normalizeTargetSize(targetSizePx);
        ImageIcon placeholder = getPlaceholderIcon(size);
        String normalized = normalizeUrl(imageUrl);
        if (normalized.isEmpty()) {
            return placeholder;
        }
        String key = buildCacheKey(normalized, size);
        ImageIcon resolved = resolveFromCacheOrDisk(normalized, key, size);
        if (resolved != null) {
            return resolved;
        }
        if (isNegativelyCached(normalized)) {
            return placeholder;
        }

        boolean[] shouldSubmit = new boolean[1];
        inFlightCallbacks.compute(key, (k, existing) -> {
            if (existing == null) {
                List<Runnable> callbacks = new ArrayList<>(2);
                if (onLoaded != null) {
                    callbacks.add(onLoaded);
                }
                shouldSubmit[0] = true;
                return callbacks;
            }
            if (onLoaded != null) {
                synchronized (existing) {
                    existing.add(onLoaded);
                }
            }
            return existing;
        });

        if (shouldSubmit[0]) {
            try {
                executor.submit(() -> fetchAndCache(normalized, key, size));
            } catch (RuntimeException ignored) {
                inFlightCallbacks.remove(key);
            }
        }
        return placeholder;
    }

    /**
     * Synchronously resolves a 48x48 thumbnail from memory cache, disk cache, or network download.
     * Intended for deterministic tests.
     */
    public ImageIcon loadBlockingForTest(String imageUrl) {
        return loadBlockingForTest(imageUrl, THUMB_SIZE);
    }

    /**
     * Synchronously resolves a {@code targetSizePx x targetSizePx} thumbnail from memory cache,
     * disk cache, or network download. Intended for deterministic tests.
     */
    public ImageIcon loadBlockingForTest(String imageUrl, int targetSizePx) {
        int size = normalizeTargetSize(targetSizePx);
        ImageIcon placeholder = getPlaceholderIcon(size);
        String normalized = normalizeUrl(imageUrl);
        if (normalized.isEmpty()) {
            return placeholder;
        }
        String key = buildCacheKey(normalized, size);
        ImageIcon resolved = resolveFromCacheOrDisk(normalized, key, size);
        if (resolved != null) {
            return resolved;
        }
        if (isNegativelyCached(normalized)) {
            return placeholder;
        }
        ImageIcon loaded = downloadAndCacheToDisk(normalized, key, size, getCacheGeneration());
        if (loaded != null) {
            failedUrls.remove(normalized);
            return loaded;
        }
        recordFailure(normalized);
        return placeholder;
    }

    private static int normalizeTargetSize(int targetSizePx) {
        return targetSizePx > 0 ? targetSizePx : THUMB_SIZE;
    }

    private static String buildCacheKey(String normalizedUrl, int size) {
        return size == THUMB_SIZE ? normalizedUrl : normalizedUrl + "#" + size;
    }

    private ImageIcon resolveFromCacheOrDisk(String normalizedUrl, String key, int size) {
        ImageIcon cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        if (isNegativelyCached(normalizedUrl)) {
            return null;
        }
        ImageIcon fromDisk = loadFromDiskCache(key, size);
        if (fromDisk != null) {
            cache.put(key, fromDisk);
        }
        return fromDisk;
    }

    private void fetchAndCache(String normalizedUrl, String key, int size) {
        long generation = getCacheGeneration();
        boolean loadedOk = false;
        try {
            ImageIcon cached = resolveFromCacheOrDisk(normalizedUrl, key, size);
            if (cached != null) {
                loadedOk = true;
            } else {
                ImageIcon loaded = downloadAndCacheToDisk(normalizedUrl, key, size, generation);
                if (loaded != null) {
                    failedUrls.remove(normalizedUrl);
                    loadedOk = true;
                } else if (generation == getCacheGeneration()) {
                    recordFailure(normalizedUrl);
                }
            }
        } catch (Exception ignored) {
            if (generation == getCacheGeneration()) {
                recordFailure(normalizedUrl);
            }
        } finally {
            List<Runnable> callbacks = inFlightCallbacks.remove(key);
            if (loadedOk && callbacks != null && !callbacks.isEmpty()) {
                List<Runnable> snapshot;
                synchronized (callbacks) {
                    snapshot = new ArrayList<>(callbacks);
                }
                if (!snapshot.isEmpty()) {
                    SwingUtilities.invokeLater(() -> {
                        for (Runnable cb : snapshot) {
                            cb.run();
                        }
                    });
                }
            }
        }
    }

    private boolean isNegativelyCached(String normalizedUrl) {
        Long failedAt = failedUrls.get(normalizedUrl);
        if (failedAt == null) {
            return false;
        }
        if ((System.currentTimeMillis() - failedAt) < FAILURE_COOLDOWN_MS) {
            return true;
        }
        failedUrls.remove(normalizedUrl, failedAt);
        return false;
    }

    private void recordFailure(String normalizedUrl) {
        if (failedUrls.size() >= MAX_FAILED_ENTRIES) {
            long now = System.currentTimeMillis();
            failedUrls.entrySet().removeIf(entry -> (now - entry.getValue()) >= FAILURE_COOLDOWN_MS);
            if (failedUrls.size() >= MAX_FAILED_ENTRIES) {
                failedUrls.clear();
            }
        }
        failedUrls.put(normalizedUrl, System.currentTimeMillis());
    }

    private ImageIcon downloadAndCacheToDisk(String normalizedUrl, String key, int size, long generation) {
        BufferedImage thumbnail = downloadThumbnailImage(normalizedUrl, size);
        if (thumbnail == null) {
            return null;
        }
        ImageIcon icon = new ImageIcon(thumbnail);
        byte[] pngBytes = null;
        try {
            pngBytes = encodePng(thumbnail);
        } catch (IOException ignored) {
        }
        return storeLoadedThumbnail(key, icon, pngBytes, generation) ? icon : null;
    }

    private synchronized long getCacheGeneration() {
        return cacheGeneration;
    }

    private synchronized boolean storeLoadedThumbnail(
            String key, ImageIcon icon, byte[] pngBytes, long expectedGeneration) {
        if (expectedGeneration != cacheGeneration) {
            return false;
        }
        cache.put(key, icon);
        if (pngBytes != null) {
            writeToDiskCache(key, pngBytes);
        }
        return true;
    }

    private BufferedImage downloadThumbnailImage(String initialUrl, int targetSize) {
        String currentUrl = initialUrl;
        for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
            if (Thread.currentThread().isInterrupted()) {
                return null;
            }
            try {
                URI uri = URI.create(currentUrl);
                String scheme = uri.getScheme();
                if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                    return null;
                }
                HttpRequest.Builder builder = HttpRequest.newBuilder()
                        .uri(uri)
                        .timeout(Duration.ofSeconds(6))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "image/avif,image/webp,image/apng,image/png,image/jpeg,image/*,*/*;q=0.8")
                        .GET();
                String referer = resolveReferer(uri);
                if (referer != null) {
                    builder.header("Referer", referer);
                }

                HttpResponse<byte[]> response = httpClient.send(
                        builder.build(), HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (isRedirectStatus(status)) {
                    String location = response.headers().firstValue("Location").orElse("");
                    String resolved = resolveRedirectUrl(uri, location);
                    if (resolved.isEmpty()) {
                        return null;
                    }
                    currentUrl = resolved;
                    continue;
                }

                if (status != 200) {
                    return null;
                }
                String contentType = response.headers()
                        .firstValue("Content-Type")
                        .orElse("")
                        .toLowerCase(Locale.ROOT);
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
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
                return scaleToThumbnail(decoded, targetSize);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private static boolean isRedirectStatus(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static String resolveRedirectUrl(URI baseUri, String rawLocation) {
        if (rawLocation == null || rawLocation.isBlank()) {
            return "";
        }
        String trimmed = rawLocation.trim();
        if (trimmed.indexOf(' ') >= 0) {
            trimmed = trimmed.replace(" ", "%20");
        }
        try {
            URI resolved = baseUri.resolve(trimmed);
            return normalizeUrl(resolved.toString());
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static String resolveReferer(URI uri) {
        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            return null;
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (lowerHost.endsWith("chaldn.com") || lowerHost.endsWith("chaldal.com")) {
            return "https://chaldal.com/";
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return null;
        }
        int port = uri.getPort();
        return port > 0 ? scheme + "://" + host + ":" + port + "/" : scheme + "://" + host + "/";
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

    private synchronized ImageIcon loadFromDiskCache(String key, int size) {
        Path cacheFile = cacheDir.resolve(cacheFileName(key));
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
            BufferedImage ready = (img.getWidth() == size && img.getHeight() == size)
                    ? img
                    : scaleToThumbnail(img, size);
            return new ImageIcon(ready);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeToDiskCache(String key, byte[] pngBytes) {
        Path tempFile = null;
        try {
            Files.createDirectories(cacheDir);
            Path target = cacheDir.resolve(cacheFileName(key));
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

    static String normalizeUrl(String imageUrl) {
        if (imageUrl == null) {
            return "";
        }
        String trimmed = imageUrl.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.regionMatches(true, 0, "data:", 0, 5)) {
            return "";
        }
        if (trimmed.startsWith("//")) {
            trimmed = "https:" + trimmed;
        }
        if (trimmed.indexOf(' ') >= 0) {
            trimmed = trimmed.replace(" ", "%20");
        }
        if (trimmed.regionMatches(true, 0, "https://", 0, 8)
                || trimmed.regionMatches(true, 0, "http://", 0, 7)) {
            return trimmed;
        }
        return "";
    }

    private static String cacheFileName(String key) {
        MessageDigest digest = SHA256_LOCAL.get();
        digest.reset();
        byte[] hash = digest.digest(key.getBytes(StandardCharsets.UTF_8));
        char[] hex = new char[hash.length * 2 + 4];
        for (int i = 0; i < hash.length; i++) {
            int v = hash[i] & 0xFF;
            hex[i * 2] = Character.forDigit(v >>> 4, 16);
            hex[i * 2 + 1] = Character.forDigit(v & 0x0F, 16);
        }
        hex[hash.length * 2] = '.';
        hex[hash.length * 2 + 1] = 'p';
        hex[hash.length * 2 + 2] = 'n';
        hex[hash.length * 2 + 3] = 'g';
        return new String(hex);
    }

    private static byte[] encodePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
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

    private static BufferedImage scaleToThumbnail(BufferedImage src, int targetSize) {
        BufferedImage current = src;
        int innerSize = targetSize == THUMB_SIZE
                ? INNER_SIZE
                : Math.max(16, targetSize - 4);

        // Progressive downscale improves clarity for high-res product images (e.g. 1320x1320).
        while (current.getWidth() > targetSize * 3 && current.getHeight() > targetSize * 3) {
            int nextW = Math.max(targetSize * 2, current.getWidth() / 2);
            int nextH = Math.max(targetSize * 2, current.getHeight() / 2);
            current = drawScaled(current, nextW, nextH);
        }

        double scale = Math.min((double) innerSize / current.getWidth(), (double) innerSize / current.getHeight());
        int drawW = Math.max(1, (int) Math.round(current.getWidth() * scale));
        int drawH = Math.max(1, (int) Math.round(current.getHeight() * scale));

        BufferedImage canvas = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int x = (targetSize - drawW) / 2;
        int y = (targetSize - drawH) / 2;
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

    private static ImageIcon createPlaceholderIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Clean neutral slate placeholder glyph over #FFFFFF product image background
        g.setColor(new Color(0x64, 0x74, 0x8B, 175));
        g.setStroke(new BasicStroke(Math.max(1.2f, size * 0.032f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        int boxW = Math.max(14, Math.round(size * 0.44f));
        int boxH = Math.max(12, Math.round(size * 0.36f));
        int bx = (size - boxW) / 2;
        int by = (size - boxH) / 2 + Math.round(size * 0.04f);
        g.drawRoundRect(bx, by, boxW, boxH, Math.max(3, size / 14), Math.max(3, size / 14));

        // Bag handle arc
        int hw = Math.max(6, Math.round(boxW * 0.46f));
        int hh = Math.max(5, Math.round(boxH * 0.42f));
        g.drawArc((size - hw) / 2, by - hh / 2, hw, hh, 0, 180);

        g.dispose();
        return new ImageIcon(img);
    }
}
