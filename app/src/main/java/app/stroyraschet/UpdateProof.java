package app.stroyraschet;

import java.io.*;
import java.security.*;
import java.security.cert.Certificate;

public final class UpdateProof {
    public static boolean verify(File apk, byte[] proof, Certificate cert)
            throws IOException, GeneralSecurityException {
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(cert);
        try (InputStream input = new FileInputStream(apk)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = input.read(buf)) != -1) verifier.update(buf, 0, n);
        }
        try {
            return verifier.verify(proof);
        } catch (SignatureException invalid) {
            return false;
        }
    }
}
