import java.nio.file.*;
import java.security.*;
import java.util.*;

class SignCatalog {
    public static void main(String[] args) throws Exception {
        var ks = KeyStore.getInstance("PKCS12");
        if (System.console() == null) throw new IllegalStateException("An interactive terminal is required");
        char[] password = System.console().readPassword("Local key password: ");
        try {
            try (var in = Files.newInputStream(Path.of(args[0]))) { ks.load(in, password); }
            var cert = ks.getCertificate("droiddeck-ai");
            var hash = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            if (!HexFormat.of().formatHex(hash).equals(args[2])) throw new SecurityException("Wrong key");
            var payload = Files.readAllBytes(Path.of(args[1]));
            var signer = Signature.getInstance(cert.getPublicKey().getAlgorithm().equals("EC") ?
                "SHA256withECDSA" : "SHA256withRSA");
            signer.initSign((PrivateKey)ks.getKey("droiddeck-ai", password));
            signer.update(payload);
            var signature = signer.sign();
            signer.initVerify(cert);
            signer.update(payload);
            if (!signer.verify(signature)) throw new SecurityException("Invalid signature");
            var enc = Base64.getEncoder();
            var envelope = String.format("{\"certificate\":\"%s\",\"payload\":\"%s\",\"signature\":\"%s\"}%n",
                enc.encodeToString(cert.getEncoded()),enc.encodeToString(payload),enc.encodeToString(signature));
            Files.writeString(Path.of(args[3]), envelope, StandardOpenOption.CREATE_NEW);
        } finally { Arrays.fill(password, '\0'); }
    }
}
