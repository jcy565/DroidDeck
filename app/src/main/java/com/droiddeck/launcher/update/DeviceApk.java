package com.droiddeck.launcher.update;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.File;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.Collections;

final class DeviceApk {
    static final String CI = "a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc";

    static String pin(X509Certificate cert) throws Exception {
        StringBuilder out = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()))
            out.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return out.toString();
    }

    static KeyStore.PrivateKeyEntry read(InputStream input, char[] password, String expected) throws Exception {
        try {
            if (password.length == 0) throw new SecurityException();
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(input, password);
            String alias = "droiddeck-ai";
            if (!store.isKeyEntry(alias)) throw new SecurityException();
            X509Certificate cert = (X509Certificate) store.getCertificate(alias);
            if (!pin(cert).equals(expected)) throw new SecurityException();
            java.security.PrivateKey key = (java.security.PrivateKey) store.getKey(alias, password);
            String type = key.getAlgorithm();
            if (!type.equals("RSA") && !type.equals("EC")) throw new SecurityException();
            Signature proof = Signature.getInstance(type.equals("RSA") ? "SHA256withRSA" : "SHA256withECDSA");
            byte[] nonce = new byte[32];
            new java.security.SecureRandom().nextBytes(nonce);
            proof.initSign(key);
            proof.update(nonce);
            byte[] response = proof.sign();
            proof.initVerify(cert);
            proof.update(nonce);
            if (!proof.verify(response)) throw new SecurityException();
            return new KeyStore.PrivateKeyEntry(key, store.getCertificateChain(alias));
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    static void verify(File apk, String expected) throws Exception {
        ApkVerifier.Result result = new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(26).build().verify();
        if (!result.isVerified() || !result.isVerifiedUsingV2Scheme() || !result.isVerifiedUsingV3Scheme()
                || result.getSignerCertificates().size() != 1
                || !expected.equals(pin(result.getSignerCertificates().get(0))))
            throw new SecurityException("APK 서명 검증 실패");
    }

    static void sign(File input, File output, KeyStore.PrivateKeyEntry entry, String expected) throws Exception {
        X509Certificate cert = (X509Certificate) entry.getCertificate();
        if (!expected.equals(pin(cert)) || CI.equals(expected)) throw new SecurityException();
        verify(input, CI);
        ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder("AI", entry.getPrivateKey(),
                Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(signer))
                .setInputApk(input).setOutputApk(output).setMinSdkVersion(26)
                .setOtherSignersSignaturesPreserved(false).setV1SigningEnabled(false)
                .setV2SigningEnabled(true).setV3SigningEnabled(true).setV4SigningEnabled(false)
                .build().sign();
        verify(output, expected);
    }
}
