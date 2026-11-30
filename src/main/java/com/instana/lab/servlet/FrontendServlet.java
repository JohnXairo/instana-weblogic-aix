package com.instana.lab.servlet;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * FrontendServlet — Punto de entrada principal.
 *
 * Realiza llamadas HTTP salientes via java.net.HttpURLConnection, que es
 * exactamente la ruta de código instrumentada por el sensor UrlConnectionExit
 * del Instana JavaTracer.
 *
 * Uso:
 *   GET /instana-lab/call
 *   GET /instana-lab/call?target=http://host:port/instana-lab/backend&delay=100&repeat=5
 *
 * Parámetros:
 *   target  - URL destino completa (default: BackendServlet local)
 *   delay   - Delay artificial en ms a pasar al backend (default: 0)
 *   repeat  - Número de llamadas salientes secuenciales por request (default: 1)
 */
@WebServlet(urlPatterns = "/call")
public class FrontendServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final int TIMEOUT_MS = 10_000;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String target = req.getParameter("target");
        if (target == null || target.isEmpty()) {
            String base = req.getScheme() + "://" + req.getServerName()
                    + ":" + req.getServerPort()
                    + req.getContextPath() + "/backend";
            target = base;
        }

        int delay  = parseIntParam(req.getParameter("delay"),  0);
        int repeat = parseIntParam(req.getParameter("repeat"), 1);

        StringBuilder sb = new StringBuilder();
        sb.append("[FrontendServlet] target=").append(target)
          .append(" delay=").append(delay)
          .append(" repeat=").append(repeat).append("\n");

        for (int i = 0; i < repeat; i++) {
            String callUrl = target
                    + (target.contains("?") ? "&" : "?")
                    + "delay=" + delay + "&seq=" + (i + 1);

            long t0 = System.currentTimeMillis();
            try {
                // -------------------------------------------------------
                // HttpURLConnection.openConnection() + connect() es el
                // método que el Instana JavaTracer intercepta cuando
                // UrlConnectionExit = true.
                // -------------------------------------------------------
                String body = httpGet(callUrl);
                long ms = System.currentTimeMillis() - t0;
                sb.append("  [seq ").append(i + 1).append("] OK ")
                  .append(ms).append(" ms — ")
                  .append(trimTo120(body)).append("\n");
            } catch (Exception ex) {
                long ms = System.currentTimeMillis() - t0;
                sb.append("  [seq ").append(i + 1).append("] ERROR ")
                  .append(ms).append(" ms — ")
                  .append(ex.getMessage()).append("\n");
            }
        }

        resp.setContentType("text/plain;charset=UTF-8");
        resp.setStatus(HttpServletResponse.SC_OK);
        PrintWriter pw = resp.getWriter();
        pw.print(sb);
        pw.flush();
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        doGet(req, resp);
    }

    // -----------------------------------------------------------------------
    // Realiza un GET HTTP usando java.net.HttpURLConnection.
    // Este es el punto exacto que instrumenta el sensor UrlConnectionExit.
    // Compatible con Java 8 (sin readAllBytes()).
    // -----------------------------------------------------------------------
    private String httpGet(String urlStr) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json, text/plain");
            conn.connect(); // <-- interceptado por UrlConnectionExit

            int status = conn.getResponseCode();
            InputStream is = (status >= 200 && status < 300)
                    ? conn.getInputStream()
                    : conn.getErrorStream();

            if (is == null) return "[HTTP " + status + " - sin cuerpo]";
            return readStream(is);
        } finally {
            conn.disconnect();
        }
    }

    // Lee un InputStream completo — compatible con Java 8
    private static String readStream(InputStream is) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = is.read(chunk)) != -1) {
            buf.write(chunk, 0, n);
        }
        return buf.toString(StandardCharsets.UTF_8.name());
    }

    private static int parseIntParam(String v, int def) {
        if (v == null || v.isEmpty()) return def;
        try { int n = Integer.parseInt(v); return n >= 0 ? n : def; }
        catch (NumberFormatException e) { return def; }
    }

    private static String trimTo120(String s) {
        if (s == null) return "";
        String t = s.trim().replace('\n', ' ');
        return t.length() > 120 ? t.substring(0, 120) + "..." : t;
    }
}
