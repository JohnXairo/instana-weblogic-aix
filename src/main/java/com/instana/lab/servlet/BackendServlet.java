package com.instana.lab.servlet;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.time.Instant;

/**
 * BackendServlet — Endpoint destino.
 *
 * Simula un servicio downstream que puede:
 *  - introducir latencia artificial (param delay)
 *  - devolver un error 500 (param fail=true)
 *  - devolver un payload JSON con info de la JVM
 *
 * Uso:
 *   GET /instana-lab/backend
 *   GET /instana-lab/backend?delay=200&fail=false&seq=1
 */
@WebServlet(urlPatterns = "/backend")
public class BackendServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        int delay   = parseIntParam(req.getParameter("delay"), 0);
        boolean fail = "true".equalsIgnoreCase(req.getParameter("fail"));
        String seq   = req.getParameter("seq");

        // Delay artificial para simular latencia de red / DB
        if (delay > 0) {
            try { Thread.sleep(delay); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }

        // Forzar error para pruebas de error-tracing
        if (fail) {
            resp.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Error simulado por param fail=true");
            return;
        }

        // Recoger info de la JVM para el payload
        MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
        long heapUsed  = mem.getHeapMemoryUsage().getUsed()  / (1024 * 1024);
        long heapMax   = mem.getHeapMemoryUsage().getMax()   / (1024 * 1024);
        long nonHeap   = mem.getNonHeapMemoryUsage().getUsed() / (1024 * 1024);
        int  threads   = ManagementFactory.getThreadMXBean().getThreadCount();
        long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

        String json = "{" +
            "\"status\":\"OK\"," +
            "\"timestamp\":\"" + Instant.now() + "\"," +
            "\"seq\":"         + (seq != null ? seq : "null") + "," +
            "\"delay_ms\":"   + delay + "," +
            "\"jvm\":{" +
                "\"heap_used_mb\":"  + heapUsed  + "," +
                "\"heap_max_mb\":"   + heapMax   + "," +
                "\"non_heap_mb\":"   + nonHeap   + "," +
                "\"threads\":"       + threads   + "," +
                "\"uptime_sec\":"    + uptimeSec +
            "}" +
        "}";

        resp.setContentType("application/json;charset=UTF-8");
        resp.setStatus(HttpServletResponse.SC_OK);
        try (PrintWriter pw = resp.getWriter()) {
            pw.print(json);
        }
    }

    private static int parseIntParam(String v, int def) {
        if (v == null || v.isEmpty()) return def;
        try { int n = Integer.parseInt(v); return n >= 0 ? n : def; }
        catch (NumberFormatException e) { return def; }
    }
}
