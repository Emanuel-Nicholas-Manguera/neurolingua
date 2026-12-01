package app.neurolingua.mobile;

import android.content.Context;
import android.util.Base64;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Each paired installation trusts only its own laptop certificate and the certificate's hostname. */
final class MariaService {
    private final File pairing;
    MariaService(Context context) { pairing = new File(context.getFilesDir(), "maria-pairing.json"); }
    boolean isPaired() { return pairing.isFile(); }

    JSONObject request(String route, String text, String item) throws Exception {
        JSONObject pair = new JSONObject(new String(Files.readAllBytes(pairing.toPath()), StandardCharsets.UTF_8));
        URL base = new URL(pair.getString("url"));
        if (!base.getProtocol().equals("https") || base.getUserInfo() != null) throw new IOException("Invalid pairing");
        byte[] der = Base64.decode(pair.getString("certificate"), Base64.DEFAULT);
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der));
        cert.checkValidity();
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null);
        trust.setCertificateEntry("laptop", cert);
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trust);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, factory.getTrustManagers(), null);
        HttpsURLConnection conn = (HttpsURLConnection) new URL(base, route).openConnection();
        try {
            conn.setSSLSocketFactory(tls.getSocketFactory());
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(50000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Authorization", "Bearer " + pair.getString("token"));
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONObject body = new JSONObject().put("text", text);
            if (item != null) body.put("item", item);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(bytes); }
            if (conn.getResponseCode() != 200) throw new IOException("Maria HTTP " + conn.getResponseCode());
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream response = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[2048];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (response.size() + n > 8192) throw new IOException("Oversized Maria response");
                    response.write(chunk, 0, n);
                }
                JSONObject reply = new JSONObject(response.toString("UTF-8"));
                if (!"qwen3.5:2b".equals(reply.optString("model"))) throw new IOException("Unexpected model");
                return reply;
            }
        } finally { conn.disconnect(); }
    }
}
