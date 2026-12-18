package com.droiddeck.launcher.update;

import android.app.Activity;
import android.os.Bundle;
import android.security.keystore.KeyProperties;
import android.security.keystore.KeyProtection;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

public final class Probe extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        new Thread(() -> {
            try {
                File dir = getFilesDir();
                File marker = new File(dir, "save-marker");
                KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                ks.load(null);
                String alias = "droiddeck-ai-update-v1";
                String pin = DeviceApk.pin((X509Certificate)java.security.cert.CertificateFactory
                        .getInstance("X.509").generateCertificate(new java.io.ByteArrayInputStream(
                        getPackageManager().getPackageInfo(getPackageName(), 64).signatures[0].toByteArray())));
                if (getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode() == 1) {
                    KeyStore.PrivateKeyEntry original;
                    try (FileInputStream in = new FileInputStream(new File(dir,"test.p12"))) {
                        original = DeviceApk.read(in,"only-fixture".toCharArray(),pin);
                    }
                    if (!new File(dir,"test.p12").delete()) throw new AssertionError();
                    ks.setEntry(alias,original,new KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                        .setUserAuthenticationRequired(true)
                        .setUserAuthenticationParameters(60,KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
                    Log.i("DeviceQA","KEY_IMPORTED");
                    KeyStore.PrivateKeyEntry entry = (KeyStore.PrivateKeyEntry)ks.getEntry(alias,null);
                    if (entry.getPrivateKey().getEncoded()!=null) throw new AssertionError();
                    DeviceApk.sign(new File(dir,"input.apk"),new File(dir,"output.apk"),entry,pin);
                    if (!marker.createNewFile()) throw new AssertionError();
                    Log.i("DeviceQA","SIGNED_OK");
                } else {
                    if (!marker.exists() || !ks.containsAlias(alias) ||
                            !pin.equals(DeviceApk.pin((X509Certificate)ks.getCertificate(alias)))) throw new AssertionError();
                    Log.i("DeviceQA","UPGRADE_OK");
                    File real = new File(dir,"real.apk");
                    if (real.exists()) {
                        DeviceApk.sign(real,new File(dir,"real-signed.apk"),
                            (KeyStore.PrivateKeyEntry)ks.getEntry(alias,null),pin);
                        Log.i("DeviceQA","REAL_APK_OK");
                    }
                }
            } catch(Throwable t) { Log.e("DeviceQA","QA_FAILURE",t); }
        }).start();
    }
}
