import java.nio.file.*;
import java.security.*;
import java.io.*;

class SignProof {
    public static void main(String[] args) throws Exception {
        char[] password = Files.readString(Path.of(args[1])).strip().toCharArray();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(Path.of(args[0]))) {
            ks.load(input, password);
        }
        if (!MessageDigest.isEqual(ks.getCertificate("release").getEncoded(),
                Files.readAllBytes(Path.of(args[2])))) throw new SecurityException("Wrong key");
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign((PrivateKey)ks.getKey("release", password));
        signature.update(Files.readAllBytes(Path.of(args[3])));
        Files.write(Path.of(args[3] + ".sig"), signature.sign());
    }
}
