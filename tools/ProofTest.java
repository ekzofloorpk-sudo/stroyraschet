import app.stroyraschet.UpdateProof;
import java.io.*;
import java.nio.file.*;
import java.security.cert.*;

class ProofTest {
    public static void main(String[] args) throws Exception {
        var cert = CertificateFactory.getInstance("X.509").generateCertificate(
                new FileInputStream("app/src/main/res/raw/release_cert.der"));
        var apk = new File(args[0]);
        var signature = Files.readAllBytes(Path.of(args[0] + ".sig"));
        if (!UpdateProof.verify(apk, signature, cert)) throw new AssertionError();
        if (UpdateProof.verify(new File(args[1]), signature, cert)) throw new AssertionError();
        signature[0] ^= 1;
        if (UpdateProof.verify(apk, signature, cert)) throw new AssertionError();
        System.out.println("Proof OK, substituted file and altered signature rejected");
    }
}
