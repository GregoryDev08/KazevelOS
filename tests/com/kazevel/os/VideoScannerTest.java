package com.kazevel.os;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Arrays;

/** Pruebas unitarias de VideoScanner (busqueda profunda interna/USB, deduplicacion y clasificacion). */
public final class VideoScannerTest {

    private static void check(boolean c, String msg) {
        if (!c) throw new AssertionError("FALLO VideoScanner: " + msg);
    }

    private static void touch(File f, byte[] data) throws Exception {
        f.getParentFile().mkdirs();
        FileOutputStream fos = new FileOutputStream(f);
        try { fos.write(data); } finally { fos.close(); }
    }

    public static void main(String[] args) throws Exception {
        File tmpRoot = Files.createTempDirectory("kv_vid_test").toFile();
        try {
            File intDir = new File(tmpRoot, "internal");
            File usbDir = new File(tmpRoot, "usb_drive");

            // Videos en rutas arbitrarias profundas (NO solo /Movies o /Download)
            touch(new File(intDir, "WhatsApp/Media/Sub1/Sub2/clip1.mp4"), new byte[]{1, 2, 3, 4});
            touch(new File(intDir, "MisCosas/Rutas/paseo.mkv"), new byte[]{5, 6, 7, 8});
            touch(new File(intDir, "MisCosas/notas.txt"), new byte[]{9}); // ignorado

            touch(new File(usbDir, "CarpetaCualquiera/movie_a.avi"), new byte[]{1, 2, 3, 4, 5});
            touch(new File(usbDir, "Videos2027/hd/road.mov"), new byte[]{2, 3, 4, 5, 6});
            touch(new File(usbDir, "hidden/.secret/nope.mp4"), new byte[]{7, 8}); // oculta

            VideoScanner.StorageRoot rInt = new VideoScanner.StorageRoot(intDir, false, "Memoria Interna");
            VideoScanner.StorageRoot rUsb = new VideoScanner.StorageRoot(usbDir, true, "USB Test");

            // Agregar raiz duplicada para verificar deduplicacion canonica
            VideoScanner.ScanResult res = VideoScanner.scanRoots(Arrays.asList(rInt, rUsb, rUsb), null);
            check(res.internal.size() == 2, "internal expected 2 got " + res.internal.size());
            check(res.externalUsb.size() == 2, "usb expected 2 got " + res.externalUsb.size());
            check(res.all.size() == 4, "total expected 4 got " + res.all.size());
            check(VideoScanner.isExternalPath("/mnt/usb_storage/USB_DISK1/clip.mp4", "/storage/emulated/0"), "usb path check");
            check(!VideoScanner.isExternalPath("/storage/emulated/0/Download/v.mp4", "/storage/emulated/0"), "internal path check");

            System.out.println("RESULTADO VideoScannerTest: TODAS las pruebas aprobadas (2 interna + 2 USB, dedup OK).");
        } finally {
            deleteRec(tmpRoot);
        }
    }

    private static void deleteRec(File f) {
        if (f.isDirectory()) {
            File[] ch = f.listFiles();
            if (ch != null) for (File c : ch) deleteRec(c);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
