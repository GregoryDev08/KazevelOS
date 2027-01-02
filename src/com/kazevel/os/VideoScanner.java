package com.kazevel.os;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Escaner universal de videos (pure Java, 100% testeable en JVM).
 * Busca TODOS los videos disponibles en TODAS las rutas de memoria interna y memorias USB/SD
 * externas sin exigir carpetas fijas, deduplica rutas canonicas y clasifica el origen.
 */
public final class VideoScanner {

    public static final String[] VIDEO_EXTS = {
            ".mp4", ".mkv", ".webm", ".3gp", ".avi", ".mov", ".m4v", ".ts", ".mpg", ".mpeg", ".flv"
    };

    private static final int MAX_DEPTH = 10;
    private static final int MAX_FILES = 1500;

    public static final class VideoItem {
        public final String path;
        public final String title;
        public final String folder;
        public final boolean isExternalUsb;
        public final String storageLabel;
        public final long sizeBytes;
        public final long lastModified;

        public VideoItem(String path, String title, String folder, boolean isExternalUsb,
                         String storageLabel, long sizeBytes, long lastModified) {
            this.path = path;
            this.title = title;
            this.folder = folder;
            this.isExternalUsb = isExternalUsb;
            this.storageLabel = storageLabel;
            this.sizeBytes = sizeBytes;
            this.lastModified = lastModified;
        }
    }

    public static final class StorageRoot {
        public final File dir;
        public final boolean isExternalUsb;
        public final String label;

        public StorageRoot(File dir, boolean isExternalUsb, String label) {
            this.dir = dir;
            this.isExternalUsb = isExternalUsb;
            this.label = label;
        }
    }

    public static final class ScanResult {
        public final List<VideoItem> all;
        public final List<VideoItem> internal;
        public final List<VideoItem> externalUsb;

        public ScanResult(List<VideoItem> internal, List<VideoItem> externalUsb) {
            this.internal = Collections.unmodifiableList(internal);
            this.externalUsb = Collections.unmodifiableList(externalUsb);
            List<VideoItem> combined = new ArrayList<VideoItem>(internal.size() + externalUsb.size());
            combined.addAll(internal);
            combined.addAll(externalUsb);
            this.all = Collections.unmodifiableList(combined);
        }
    }

    public static boolean isVideoFile(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : VIDEO_EXTS) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    public static String cleanTitle(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base.replace('_', ' ').trim();
    }

    private static boolean shouldSkipDir(String name) {
        if (name == null || name.isEmpty()) return true;
        if (name.startsWith(".")) return true;
        String lower = name.toLowerCase(Locale.ROOT);
        return "android".equals(lower) || "lost.dir".equals(lower) || "system volume information".equals(lower);
    }

    /** Escanea de forma recursiva todas las raices provistas, separando Interna vs USB Externa. */
    public static ScanResult scanRoots(List<StorageRoot> roots, List<VideoItem> extraMediaStoreItems) {
        Set<String> seenKeys = new HashSet<String>();
        Set<String> visitedDirs = new HashSet<String>();
        List<VideoItem> internal = new ArrayList<VideoItem>();
        List<VideoItem> external = new ArrayList<VideoItem>();

        if (extraMediaStoreItems != null) {
            for (VideoItem item : extraMediaStoreItems) {
                if (item == null || item.path == null || item.path.isEmpty()) continue;
                File f = new File(item.path);
                if (!f.exists() || !f.isFile()) continue;
                String key = dedupKey(f);
                if (seenKeys.add(key)) {
                    if (item.isExternalUsb) external.add(item);
                    else internal.add(item);
                }
            }
        }

        if (roots != null) {
            for (StorageRoot root : roots) {
                if (root == null || root.dir == null || !root.dir.exists() || !root.dir.isDirectory()) continue;
                walk(root.dir, root, 0, seenKeys, visitedDirs, internal, external);
                if (internal.size() + external.size() >= MAX_FILES) break;
            }
        }

        Comparator<VideoItem> byTitle = new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                return a.title.compareToIgnoreCase(b.title);
            }
        };
        Collections.sort(internal, byTitle);
        Collections.sort(external, byTitle);
        return new ScanResult(internal, external);
    }

    private static void walk(File dir, StorageRoot root, int depth,
                             Set<String> seenKeys, Set<String> visitedDirs,
                             List<VideoItem> internal, List<VideoItem> external) {
        if (depth > MAX_DEPTH || internal.size() + external.size() >= MAX_FILES) return;
        String canonDir = canonical(dir);
        if (!visitedDirs.add(canonDir)) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (internal.size() + external.size() >= MAX_FILES) return;
            if (child == null) continue;
            String name = child.getName();
            if (child.isDirectory()) {
                if (shouldSkipDir(name)) continue;
                walk(child, root, depth + 1, seenKeys, visitedDirs, internal, external);
            } else if (child.isFile() && isVideoFile(name)) {
                String key = dedupKey(child);
                if (!seenKeys.add(key)) continue;
                File parent = child.getParentFile();
                String folderName = parent != null ? parent.getName() : root.label;
                VideoItem item = new VideoItem(
                        canonical(child),
                        cleanTitle(name),
                        folderName,
                        root.isExternalUsb,
                        root.label,
                        child.length(),
                        child.lastModified()
                );
                if (root.isExternalUsb) external.add(item);
                else internal.add(item);
            }
        }
    }

    private static String canonical(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    private static String dedupKey(File f) {
        return canonical(f).toLowerCase(Locale.ROOT) + "|" + f.length();
    }

    /** Deduce si una ruta corresponde a almacenamiento USB/SD externo en radios y Android 5-15. */
    public static boolean isExternalPath(String path, String internalRootPath) {
        if (path == null) return false;
        String norm = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        if (internalRootPath != null && !internalRootPath.isEmpty()) {
            String intNorm = internalRootPath.replace('\\', '/').toLowerCase(Locale.ROOT);
            if (norm.startsWith(intNorm)) return false;
        }
        if (norm.startsWith("/storage/emulated/") || norm.startsWith("/sdcard/")) return false;
        return norm.startsWith("/storage/")
                || norm.startsWith("/mnt/usb")
                || norm.startsWith("/mnt/media_rw")
                || norm.startsWith("/mnt/ext")
                || norm.startsWith("/usb");
    }

    private VideoScanner() { }
}
