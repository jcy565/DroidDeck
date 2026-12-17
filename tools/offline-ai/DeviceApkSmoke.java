package com.droiddeck.launcher.update;

import java.io.*;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

public final class DeviceApkSmoke {
    public static void main(String[] args) throws Exception {
        File apk = new File(args[0]), result = new File(args[1]);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream input = new FileInputStream(args[2])) {
            ks.load(input, "fixture-only".toCharArray());
        }
        String pin = DeviceApk.pin((X509Certificate)ks.getCertificate("droiddeck-ai"));
        try (InputStream input = new FileInputStream(args[2])) {
            DeviceApk.read(input,"fixture-only".toCharArray(),DeviceApk.CI);
            throw new AssertionError("wrong pin accepted");
        } catch (SecurityException expected) {}
        char[] password = "fixture-only".toCharArray();
        KeyStore.PrivateKeyEntry entry;
        try (InputStream input = new FileInputStream(args[2])) {
            entry = DeviceApk.read(input,password,pin);
        }
        for (char c:password) if (c != 0) throw new AssertionError("password retained");
        DeviceApk.sign(apk,result,entry,pin);
        try {
            DeviceApk.verify(result,DeviceApk.CI);
            throw new AssertionError("wrong signer accepted");
        } catch (SecurityException expected) {}
        System.out.println("DEVICE_APK_SIGN_PASS");
    }
}
