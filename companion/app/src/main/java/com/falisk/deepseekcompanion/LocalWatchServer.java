package com.falisk.deepseekcompanion;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LocalWatchServer {
    private static final int PORT = 18766;
    private static volatile ServerSocket serverSocket;
    private static volatile boolean running = false;
    private static Thread acceptThread;
    private static ExecutorService pool;

    public static synchronized void start(Context ctx) {
        if (running) return;
        running = true;
        final Context appCtx = ctx.getApplicationContext();
        pool = Executors.newFixedThreadPool(4);
        acceptThread = new Thread(() -> {
            try {
                while (running) {
                    try {
                        ServerSocket ss = new ServerSocket();
                        ss.setReuseAddress(true);
                        ss.bind(new java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 16);
                        serverSocket = ss;
                        while (running && !ss.isClosed()) {
                            final Socket client = ss.accept();
                            if (pool != null && !pool.isShutdown()) {
                                pool.submit(() -> handleClient(appCtx, client));
                            } else {
                                client.close();
                            }
                        }
                    } catch (IOException ignored) {
                        if (running) {
                            try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored2) {}
                            serverSocket = null;
                            try { Thread.sleep(500); } catch (InterruptedException ie) { break; }
                        }
                    }
                }
            } finally {
                running = false;
            }
        }, "LocalWatchServer");
        acceptThread.start();
    }

    public static synchronized void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {}
        serverSocket = null;
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    private static void handleClient(Context ctx, Socket socket) {
        try {
            socket.setSoTimeout(5000);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;

            int contentLength = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                String low = line.toLowerCase();
                if (low.startsWith("content-length:")) {
                    try {
                        contentLength = Integer.parseInt(line.substring(15).trim());
                    } catch (NumberFormatException ignored) {}
                }
            }

            String body = "";
            if (contentLength > 0 && contentLength < 1024 * 1024) {
                byte[] buf = new byte[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = in.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body = new String(buf, 0, read, StandardCharsets.UTF_8);
            }

            DeepSeekRepository repo = DeepSeekRepository.get(ctx);
            String jsonResp;
            if (requestLine.startsWith("POST /hook")) {
                repo.updateHookContextFromJson(body);
                jsonResp = "{\"ok\":true}";
            } else if (requestLine.startsWith("POST /cmd")) {
                jsonResp = repo.handleCommand(body);
            } else {
                jsonResp = repo.buildStateJson();
            }

            byte[] bytes = jsonResp.getBytes(StandardCharsets.UTF_8);
            OutputStream out = socket.getOutputStream();
            String headers = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: " + bytes.length + "\r\n" +
                    "Connection: close\r\n\r\n";
            out.write(headers.getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private static String readLine(BufferedInputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') baos.write(b);
        }
        if (b == -1 && baos.size() == 0) return null;
        return baos.toString("UTF-8");
    }
}
