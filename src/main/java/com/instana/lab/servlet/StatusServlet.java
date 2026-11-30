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
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.time.Instant;
import java.util.Map;

/**
 * StatusServlet — Health-check e info de la JVM.
 *
 * Uso: GET /instana-lab/status
 *
 * Devuelve un JSON con:
 *  - estado de la app
 *  - version de Java / OS
 *  - métricas de heap y threads
 *  - variables de entorno relevantes para Instana
 */
@WebServlet(urlPatterns = "/status")
public class StatusServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        RuntimeMXBean rt  = ManagementFactory.getRuntimeMXBean();
        MemoryMXBean  mem = ManagementFactory.getMemoryMXBean();
        ThreadMXBean  thr = ManagementFactory.getThreadMXBean();

        long heapUsed = mem.getHeapMemoryUsage().getUsed()  / (1024 * 1024);
        long heapMax  = mem.getHeapMemoryUsage().getMax()   / (1024 * 1024);
        long nonHeap  = mem.getNonHeapMemoryUsage().getUsed() / (1024 * 1024);
        long uptime   = rt.getUptime() / 1000;

        // Buscar variables de entorno relacionadas con Instana
        Map<String, String> env = System.getenv();
        String instanaHost = env.getOrDefault("INSTANA_AGENT_HOST", "(no definida)");
        String instanaPort = env.getOrDefault("INSTANA_AGENT_PORT", "(no definida)");
        String urlConnExit = System.getProperty(
                "com.instana.javatracer.UrlConnectionExit", "(no definida como sysprop)");

        String json = "{" +
            "\"app\":\"instana-lab\"," +
            "\"status\":\"UP\"," +
            "\"timestamp\":\"" + Instant.now() + "\"," +
            "\"java\":{" +
                "\"version\":\""  + System.getProperty("java.version")  + "\"," +
                "\"vendor\":\""   + System.getProperty("java.vendor")   + "\"," +
                "\"vm_name\":\"" + System.getProperty("java.vm.name")   + "\"" +
            "}," +
            "\"os\":{" +
                "\"name\":\""    + System.getProperty("os.name")    + "\"," +
                "\"arch\":\""    + System.getProperty("os.arch")    + "\"," +
                "\"version\":\"" + System.getProperty("os.version") + "\"" +
            "}," +
            "\"jvm\":{" +
                "\"heap_used_mb\":" + heapUsed + "," +
                "\"heap_max_mb\":"  + heapMax  + "," +
                "\"non_heap_mb\":"  + nonHeap  + "," +
                "\"threads\":"      + thr.getThreadCount() + "," +
                "\"uptime_sec\":"   + uptime +
            "}," +
            "\"instana\":{" +
                "\"INSTANA_AGENT_HOST\":\""        + instanaHost + "\"," +
                "\"INSTANA_AGENT_PORT\":\""        + instanaPort + "\"," +
                "\"UrlConnectionExit_sysprop\":\"" + urlConnExit + "\"" +
            "}" +
        "}";

        resp.setContentType("application/json;charset=UTF-8");
        resp.setStatus(HttpServletResponse.SC_OK);
        try (PrintWriter pw = resp.getWriter()) {
            pw.print(json);
        }
    }
}
