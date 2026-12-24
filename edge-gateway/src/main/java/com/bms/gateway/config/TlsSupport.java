package com.bms.gateway.config;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * 双向 TLS 支持（mqtt-protocol 0：网关通过 mTLS 访问平台 8443 与 MQTT 8883）。
 *
 * <p>证书/私钥均为 PEM；私钥必须是 PKCS#8（{@code BEGIN PRIVATE KEY}）。
 */
public final class TlsSupport {

    private TlsSupport() {
    }

    public static SSLContext create(String caFile, String certFile, String keyFile) {
        try {
            KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
            trustStore.load(null, null);
            int index = 0;
            for (X509Certificate certificate : readCertificates(caFile)) {
                trustStore.setCertificateEntry("ca-" + index++, certificate);
            }
            TrustManagerFactory trustManagerFactory =
                    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagerFactory.init(trustStore);

            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            keyStore.load(null, null);
            X509Certificate clientCertificate = readCertificates(certFile).get(0);
            PrivateKey privateKey = readPrivateKey(keyFile);
            keyStore.setKeyEntry("gateway", privateKey, new char[0],
                    new Certificate[] {clientCertificate});
            KeyManagerFactory keyManagerFactory =
                    KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagerFactory.init(keyStore, new char[0]);

            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), null);
            return context;
        } catch (Exception ex) {
            throw new IllegalStateException("初始化双向 TLS 失败", ex);
        }
    }

    private static List<X509Certificate> readCertificates(String pemFile) throws Exception {
        String pem = Files.readString(Path.of(pemFile), StandardCharsets.US_ASCII);
        List<X509Certificate> certificates = new ArrayList<>();
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        for (String block : pem.split("-----END CERTIFICATE-----")) {
            int begin = block.indexOf("-----BEGIN CERTIFICATE-----");
            if (begin < 0) {
                continue;
            }
            String base64 = block.substring(begin + "-----BEGIN CERTIFICATE-----".length())
                    .replaceAll("\\s", "");
            byte[] der = Base64.getDecoder().decode(base64);
            certificates.add((X509Certificate) factory.generateCertificate(new ByteArrayInputStream(der)));
        }
        if (certificates.isEmpty()) {
            throw new IllegalArgumentException("PEM 文件中没有证书：" + pemFile);
        }
        return certificates;
    }

    private static PrivateKey readPrivateKey(String pemFile) throws Exception {
        String pem = Files.readString(Path.of(pemFile), StandardCharsets.US_ASCII);
        int begin = pem.indexOf("-----BEGIN PRIVATE KEY-----");
        int end = pem.indexOf("-----END PRIVATE KEY-----");
        if (begin < 0 || end < 0) {
            throw new IllegalArgumentException("私钥必须是 PKCS#8 PEM（BEGIN PRIVATE KEY）：" + pemFile);
        }
        String base64 = pem.substring(begin + "-----BEGIN PRIVATE KEY-----".length(), end)
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(der);
        for (String algorithm : List.of("RSA", "EC", "Ed25519")) {
            try {
                return KeyFactory.getInstance(algorithm).generatePrivate(spec);
            } catch (Exception ignored) {
                // 尝试下一种算法
            }
        }
        throw new IllegalArgumentException("无法解析私钥：" + pemFile);
    }
}
