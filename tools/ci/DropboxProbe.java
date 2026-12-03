import com.smarted.simpledownloader.net.DownloadException;
import com.smarted.simpledownloader.net.HttpDownloader;
import com.smarted.simpledownloader.util.DownloadLinks;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * Diagnostico temporario (CI): testa um link de APK contra o servidor real usando
 * o mesmo codigo do app (DownloadLinks + HttpDownloader) e mostra o que cada forma
 * do link responde.
 */
public class DropboxProbe {

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].trim().isEmpty()) {
            System.out.println("informe o link do APK");
            return;
        }
        String raw = args[0];
        System.out.println("=== link original (dl=0) ===");
        head(raw, true);
        List<String> variants = DownloadLinks.variants(raw);
        System.out.println("=== " + variants.size() + " formas do link ===");
        String winner = null;
        int index = 0;
        for (String url : variants) {
            index++;
            System.out.println("--- forma " + index + " ---");
            boolean zip = head(url, true);
            head(url, false);
            if (zip && winner == null) {
                winner = url;
            }
        }
        System.out.println("=== download completo com HttpDownloader ===");
        System.out.println("forma escolhida: "
                + (winner == null ? "(nenhuma respondeu com ZIP; usa a primeira)" : "a primeira que respondeu com ZIP"));
        File target = new File("/tmp/probe/app.apk");
        try {
            HttpDownloader.download(winner != null ? winner : variants.get(0), target,
                    (downloaded, total) -> { }, null);
            System.out.println("baixado: " + target.length() + " bytes");
            ZipFile zip = new ZipFile(target);
            System.out.println("AndroidManifest.xml presente: " + (zip.getEntry("AndroidManifest.xml") != null));
            System.out.println("entradas no APK: " + zip.size());
            zip.close();
        } catch (DownloadException e) {
            System.out.println("FALHOU: kind=" + e.kind + " http=" + e.httpCode + " host=" + e.host
                    + " msg=" + e.getMessage());
        }
    }

    /** true se a resposta final for 200 com cabecalho de ZIP. */
    private static boolean head(String url, boolean browserUa) {
        String current = url;
        HttpURLConnection conn = null;
        try {
            int redirects = 0;
            while (true) {
                conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(20000);
                if (browserUa) {
                    conn.setRequestProperty("User-Agent", HttpDownloader.USER_AGENT);
                }
                int code = conn.getResponseCode();
                String location = conn.getHeaderField("Location");
                if (code >= 300 && code < 400 && location != null && redirects++ < 10) {
                    current = new URL(new URL(current), location).toString();
                    conn.disconnect();
                    conn = null;
                    continue;
                }
                String type = conn.getContentType();
                String length = conn.getHeaderField("Content-Length");
                String magic = "";
                boolean zip = false;
                if (code == 200) {
                    InputStream in = conn.getInputStream();
                    byte[] b = new byte[4];
                    int read = in.read(b);
                    in.close();
                    magic = read == 4 ? String.format("%02X%02X%02X%02X", b[0], b[1], b[2], b[3]) : "(vazio)";
                    zip = read == 4 && b[0] == 0x50 && b[1] == 0x4B;
                }
                System.out.println((browserUa ? "[navegador] " : "[padrao]     ")
                        + where(current) + " -> " + code + " type=" + type + " len=" + length + " magic=" + magic);
                return zip;
            }
        } catch (Exception e) {
            System.out.println((browserUa ? "[navegador] " : "[padrao]     ") + where(current) + " -> EXCEPTION " + e);
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** Host + caminho (sem a query, para nao expor parametros do link). */
    private static String where(String url) {
        try {
            URL parsed = new URL(url);
            return parsed.getHost() + parsed.getPath();
        } catch (Exception e) {
            return url;
        }
    }
}
