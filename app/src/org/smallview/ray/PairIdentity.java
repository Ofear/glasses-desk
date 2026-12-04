package org.smallview.ray;

import android.content.Context;
import android.util.AtomicFile;
import org.bouncycastle.x509.X509V3CertificateGenerator;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;
import javax.security.auth.x500.X500Principal;

final class PairIdentity {
    private static final String ENTRY = "small-screen";
    private static final String DEVICE_NAME = "GlassesDesk";
    private static final X500Principal DEVICE_SUBJECT = new X500Principal("CN=" + DEVICE_NAME);
    private static final char[] EMPTY_PASSWORD = {};
    final PrivateKey privateKey;
    final Certificate certificate;

    private PairIdentity(PrivateKey key, Certificate cert) {
        privateKey = key;
        certificate = cert;
    }

    String deviceName() {
        // Android uses the key and name together. Keep the old name for old keys.
        if (certificate instanceof X509Certificate
                && DEVICE_SUBJECT.equals(((X509Certificate) certificate).getSubjectX500Principal()))
            return DEVICE_NAME;
        return "Small Screen";
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "wireless-identity.p12"));
    }

    static boolean saved(Context context) {
        return file(context).getBaseFile().isFile();
    }

    static PairIdentity load(Context context) throws Exception {
        AtomicFile file = file(context);
        if (!file.getBaseFile().exists()) return null;
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (FileInputStream in = file.openRead()) {
            store.load(in, EMPTY_PASSWORD);
        }
        return new PairIdentity((PrivateKey) store.getKey(ENTRY, EMPTY_PASSWORD), store.getCertificate(ENTRY));
    }

    @SuppressWarnings("deprecation")
    static PairIdentity create() throws Exception {
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        KeyPair pair = rsa.generateKeyPair();
        X509V3CertificateGenerator cert = new X509V3CertificateGenerator();
        cert.setSubjectDN(DEVICE_SUBJECT);
        cert.setIssuerDN(DEVICE_SUBJECT);
        cert.setSerialNumber(new BigInteger(127, new SecureRandom()).add(BigInteger.ONE));
        long now = System.currentTimeMillis();
        cert.setNotBefore(new Date(now - 86400000L));
        cert.setNotAfter(new Date(now + 3650L * 86400000L));
        cert.setPublicKey(pair.getPublic());
        cert.setSignatureAlgorithm("SHA256WithRSA");
        return new PairIdentity(pair.getPrivate(), cert.generate(pair.getPrivate()));
    }

    void save(Context context) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null);
        store.setKeyEntry(ENTRY, privateKey, EMPTY_PASSWORD, new Certificate[]{certificate});
        AtomicFile file = file(context);
        FileOutputStream out = file.startWrite();
        try {
            store.store(out, EMPTY_PASSWORD);
            file.finishWrite(out);
        } catch (Exception ex) {
            file.failWrite(out);
            throw ex;
        }
    }

    static void forget(Context context) {
        file(context).delete();
    }
}
