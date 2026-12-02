package com.falisk.deepseekcompanion.xposed;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.URLConnection;
import java.net.InetSocketAddress;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class DeepSeekHook implements IXposedHookLoadPackage {
    private static final String TARGET_PKG = "com.deepseek.chat";
    private static final String COMPANION_PKG = "com.falisk.deepseekcompanion";
    private static final String COMPANION_RECEIVER = "com.falisk.deepseekcompanion.HookReceiver";
    private static final String ACTION_HOOK_DATA = "com.falisk.deepseekcompanion.ACTION_HOOK_DATA";

    private static volatile Context appContext;
    private static volatile String lastToken = "";
    private static volatile String hookDebug = "";
    private static volatile boolean powStarted = false;
    private static volatile ClassLoader appClassLoader;
    private static volatile long lastSendMs = 0L;
    private static final ConcurrentHashMap<String, String> capturedHeaders = new ConcurrentHashMap<>();
    private static final ExecutorService netExec = Executors.newSingleThreadExecutor();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PKG.equals(lpparam.packageName)) return;

        appClassLoader = lpparam.classLoader;
        startPowServer();
        pushToCompanion(true);
        try { hookApplication(); } catch (Throwable t) { XposedBridge.log("DeepSeekHook app err: " + t.getMessage()); }
        try { hookActivityResume(); } catch (Throwable t) { XposedBridge.log("DeepSeekHook act err: " + t.getMessage()); }
        try { hookHttpURLConnection(); } catch (Throwable t) { XposedBridge.log("DeepSeekHook http err: " + t.getMessage()); }
        try { hookKtorHeaders(lpparam.classLoader); } catch (Throwable t) { XposedBridge.log("DeepSeekHook ktor err: " + t.getMessage()); }
        try { hookSslPlaintext(lpparam.classLoader); } catch (Throwable t) { XposedBridge.log("DeepSeekHook ssl err: " + t.getMessage()); }
        try { hookMmkv(lpparam.classLoader); } catch (Throwable t) { XposedBridge.log("DeepSeekHook mmkv err: " + t.getMessage()); }
        XposedBridge.log("DeepSeekHook: initialized for " + lpparam.packageName);
    }

    private void hookApplication() {
        XposedHelpers.findAndHookMethod(Application.class, "onCreate", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                appContext = (Context) param.thisObject;
                pushToCompanion(true);
            }
        });
    }

    private void hookActivityResume() {
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (appContext == null && param.thisObject instanceof Context) {
                    appContext = ((Context) param.thisObject).getApplicationContext();
                }
                pushToCompanion(true);
            }
        });
    }

    private void hookHttpURLConnection() {
        XC_MethodHook headerHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 2) return;
                String key = String.valueOf(param.args[0]);
                String val = String.valueOf(param.args[1]);
                processHeader(key, val);
            }
        };
        XposedHelpers.findAndHookMethod(URLConnection.class, "setRequestProperty", String.class, String.class, headerHook);
        XposedHelpers.findAndHookMethod(URLConnection.class, "addRequestProperty", String.class, String.class, headerHook);
    }

    private static synchronized void startPowServer() {
        if (powStarted) return;
        powStarted = true;
        new Thread(() -> {
            try (ServerSocket ss = new ServerSocket(18767, 8, InetAddress.getByName("127.0.0.1"))) {
                while (true) {
                    try (Socket s = ss.accept()) {
                        s.setSoTimeout(5000);
                        BufferedInputStream in = new BufferedInputStream(s.getInputStream());
                        String line;
                        int len = 0;
                        while ((line = readLine(in)) != null && !line.isEmpty()) {
                            if (line.toLowerCase().startsWith("content-length:")) {
                                try { len = Integer.parseInt(line.substring(15).trim()); } catch (Throwable ignored) {}
                            }
                        }
                        byte[] buf = new byte[Math.max(0, Math.min(len, 65536))];
                        int r = 0;
                        while (r < buf.length) {
                            int n = in.read(buf, r, buf.length - r);
                            if (n < 0) break;
                            r += n;
                        }
                        JSONObject req = new JSONObject(new String(buf, 0, r, StandardCharsets.UTF_8));
                        long ans = solvePow(req.optString("challenge", ""), req.optString("prefix", ""), req.optLong("difficulty", 144000));
                        byte[] resp = ("{\"answer\":" + ans + "}").getBytes(StandardCharsets.UTF_8);
                        OutputStream os = s.getOutputStream();
                        os.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + resp.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        os.write(resp);
                        os.flush();
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable t) {
                XposedBridge.log("DeepSeekHook PoW server err: " + t.getMessage());
            }
        }, "DeepSeekPowServer").start();
    }

    private static String readLine(BufferedInputStream in) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') baos.write(b);
        }
        return (b == -1 && baos.size() == 0) ? null : baos.toString("UTF-8");
    }

    private static long solvePow(String challenge, String prefix, long difficulty) throws Exception {
        Class<?> cls = Class.forName("com.deepseek.crypto.PowCalculator", true, appClassLoader);
        Field f = cls.getDeclaredField("a");
        f.setAccessible(true);
        Object inst = f.get(null);
        Method m = cls.getDeclaredMethod("calculateDeepSeekHashV1Pow", String.class, String.class, long.class);
        m.setAccessible(true);
        Object res = m.invoke(inst, challenge, prefix, difficulty);
        return ((Number) res).longValue();
    }

    private void hookSslPlaintext(ClassLoader cl) {
        String[] clsNames = new String[]{
                "com.android.org.conscrypt.ConscryptFileDescriptorSocket$SSLOutputStream",
                "com.android.org.conscrypt.ConscryptEngineSocket$SSLOutputStream"
        };
        XC_MethodHook writeHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 3) return;
                if (!(param.args[0] instanceof byte[])) return;
                byte[] buf = (byte[]) param.args[0];
                int off = (Integer) param.args[1];
                int len = (Integer) param.args[2];
                if (len < 20 || len > 16384 || off < 0 || off + len > buf.length) return;
                String chunk = new String(buf, off, len, StandardCharsets.US_ASCII);
                if (chunk.contains("Authorization:") || chunk.contains("authorization:") || chunk.contains("x-client-")) {
                    for (String line : chunk.split("\r?\n")) {
                        int colon = line.indexOf(':');
                        if (colon > 0) {
                            String k = line.substring(0, colon).trim();
                            String v = line.substring(colon + 1).trim();
                            processHeader(k, v);
                        }
                    }
                }
            }
        };
        for (String name : clsNames) {
            Class<?> c = XposedHelpers.findClassIfExists(name, cl);
            if (c == null) c = XposedHelpers.findClassIfExists(name, ClassLoader.getSystemClassLoader());
            if (c != null) {
                try { XposedHelpers.findAndHookMethod(c, "write", byte[].class, int.class, int.class, writeHook); } catch (Throwable ignored) {}
            }
        }
    }

    private void hookKtorHeaders(ClassLoader cl) {
        Class<?> u67Cls = XposedHelpers.findClassIfExists("u67", cl);
        Class<?> g23Cls = XposedHelpers.findClassIfExists("g23", cl);
        hookDebug = "u67=" + (u67Cls != null) + ",g23=" + (g23Cls != null);
        if (g23Cls != null) {
            XC_MethodHook g23Hook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length == 2 && param.args[0] instanceof String && param.args[1] instanceof String) {
                        processHeader((String) param.args[0], (String) param.args[1]);
                    }
                }
            };
            try { XposedBridge.hookAllMethods(g23Cls, "k0", g23Hook); } catch (Throwable ignored) {}
            try { XposedBridge.hookAllMethods(g23Cls, "d1", g23Hook); } catch (Throwable ignored) {}
        }
        if (u67Cls == null) return;
        XposedBridge.hookAllMethods(u67Cls, "s", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args != null && param.args.length == 2 && param.args[1] instanceof String) {
                    String tok = ((String) param.args[1]).trim();
                    if (!tok.isEmpty() && !tok.equals(lastToken)) {
                        lastToken = tok;
                        pushToCompanion(true);
                    }
                }
            }
        });
        XposedBridge.hookAllMethods(u67Cls, "A", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args != null && param.args.length == 3 && param.args[1] instanceof String && param.args[2] != null) {
                    processHeader((String) param.args[1], String.valueOf(param.args[2]));
                }
            }
        });
    }

    private void hookMmkv(ClassLoader cl) {
        try {
            Class<?> mmkvCls = XposedHelpers.findClass("com.tencent.mmkv.MMKV", cl);
            XC_MethodHook readHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 1) return;
                    String key = String.valueOf(param.args[0]);
                    Object res = param.getResult();
                    if (res instanceof String) {
                        inspectMmkvPair(key, (String) res);
                    }
                }
            };
            XC_MethodHook writeHook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2) return;
                    String key = String.valueOf(param.args[0]);
                    Object val = param.args[1];
                    if (val instanceof String) {
                        inspectMmkvPair(key, (String) val);
                    }
                }
            };
            for (String m : new String[]{"j", "decodeString"}) {
                try { XposedHelpers.findAndHookMethod(mmkvCls, m, String.class, readHook); } catch (Throwable ignored) {}
            }
            for (String m : new String[]{"k", "decodeString", "getString"}) {
                try { XposedHelpers.findAndHookMethod(mmkvCls, m, String.class, String.class, readHook); } catch (Throwable ignored) {}
            }
            for (String m : new String[]{"p", "encode", "putString"}) {
                try { XposedHelpers.findAndHookMethod(mmkvCls, m, String.class, String.class, writeHook); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            XposedBridge.log("DeepSeekHook MMKV hook skipped: " + t.getMessage());
        }
    }

    private static void inspectMmkvPair(String key, String val) {
        if (val == null || val.isEmpty()) return;
        String lk = key.toLowerCase();
        if ("key_user_info".equals(lk) || lk.contains("user_info")) {
            try {
                JSONObject u = new JSONObject(val);
                String tok = u.optString("token", "");
                if (tok.isEmpty()) tok = u.optString("access_token", "");
                if (tok.isEmpty()) tok = u.optString("user_token", "");
                if (!tok.isEmpty()) {
                    lastToken = tok.trim();
                    hookDebug = "mmkv:" + key + "(" + lastToken.length() + ")";
                    pushToCompanion(true);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        if (lk.equals("key_settings_token") || lk.startsWith("kv_remote_settings_") || lk.contains("volc") || lk.contains("apm") || lk.contains("tea") || lk.contains("bd_") || lk.contains("device") || lk.contains("push") || lk.contains("fcm")) {
            return;
        }
        if (lk.contains("token") || lk.contains("auth")) {
            String extracted = extractTokenCandidate(val);
            if (extracted != null) {
                hookDebug = "mmkv:" + key + "(" + extracted.length() + ")";
                if (lastToken.isEmpty() || !extracted.equals(lastToken)) {
                    lastToken = extracted;
                    pushToCompanion(true);
                }
            } else {
                hookDebug = "mmkv_raw:" + key + "(" + val.length() + ")";
                pushToCompanion(false);
            }
        }
    }

    private static String extractTokenCandidate(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("Bearer ")) {
            trimmed = trimmed.substring(7).trim();
        }
        if (trimmed.startsWith("{") && trimmed.contains("value")) {
            int idx = trimmed.indexOf("\"value\"");
            if (idx >= 0) {
                int q1 = trimmed.indexOf('"', idx + 7);
                int q2 = q1 >= 0 ? trimmed.indexOf('"', q1 + 1) : -1;
                if (q1 >= 0 && q2 > q1) {
                    return trimmed.substring(q1 + 1, q2);
                }
            }
        }
        if (trimmed.length() >= 20 && !trimmed.contains(" ") && !trimmed.startsWith("{")) {
            return trimmed;
        }
        return null;
    }

    private static void processHeader(String key, String val) {
        if (key == null || val == null) return;
        String lk = key.toLowerCase();
        boolean changed = false;
        if ("authorization".equals(lk) && val.startsWith("Bearer ")) {
            String tok = val.substring(7).trim();
            if (!tok.isEmpty() && !tok.equals(lastToken)) {
                lastToken = tok;
                changed = true;
            }
        } else if (lk.startsWith("x-client-") || "user-agent".equals(lk) || "cookie".equals(lk)) {
            String prev = capturedHeaders.put(lk, val);
            if (!val.equals(prev)) changed = true;
        }
        if (changed) {
            pushToCompanion("authorization".equals(lk));
        }
    }

    private static void pushToCompanion(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastSendMs < 1500) return;
        lastSendMs = now;

        final String tokSnapshot = lastToken;
        final Map<String, String> hdrSnapshot = new ConcurrentHashMap<>(capturedHeaders);

        // 1. Raw TCP Socket to 127.0.0.1:18766 (bypasses usesCleartextTraffic="false" in com.deepseek.chat)
        netExec.submit(() -> {
            try (Socket sock = new Socket()) {
                sock.connect(new InetSocketAddress("127.0.0.1", 18766), 2000);
                sock.setSoTimeout(2000);
                JSONObject json = new JSONObject();
                json.put("hook_alive", true);
                json.put("timestamp", now);
                if (!tokSnapshot.isEmpty()) json.put("bearer_token", tokSnapshot);
                if (!hookDebug.isEmpty()) json.put("debug", hookDebug);
                JSONObject hdrObj = new JSONObject();
                for (Map.Entry<String, String> e : hdrSnapshot.entrySet()) {
                    hdrObj.put(e.getKey(), e.getValue());
                }
                json.put("headers", hdrObj);

                byte[] bodyBytes = json.toString().getBytes(StandardCharsets.UTF_8);
                String req = "POST /hook HTTP/1.1\r\n" +
                        "Host: 127.0.0.1:18766\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: " + bodyBytes.length + "\r\n" +
                        "Connection: close\r\n\r\n";
                OutputStream os = sock.getOutputStream();
                os.write(req.getBytes(StandardCharsets.US_ASCII));
                os.write(bodyBytes);
                os.flush();
            } catch (Throwable t) {
                XposedBridge.log("DeepSeekHook socket push error: " + t.getMessage());
            }
        });

        // 2. Secondary: Explicit Broadcast
        Context ctx = appContext;
        if (ctx != null) {
            try {
                Intent intent = new Intent(ACTION_HOOK_DATA);
                intent.setComponent(new ComponentName(COMPANION_PKG, COMPANION_RECEIVER));
                intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                intent.putExtra("hook_alive", true);
                intent.putExtra("timestamp", now);
                if (!tokSnapshot.isEmpty()) intent.putExtra("bearer_token", tokSnapshot);
                Bundle hdrs = new Bundle();
                for (Map.Entry<String, String> e : hdrSnapshot.entrySet()) {
                    hdrs.putString(e.getKey(), e.getValue());
                }
                intent.putExtra("headers", hdrs);
                ctx.sendBroadcast(intent);
            } catch (Throwable t) {
                XposedBridge.log("DeepSeekHook broadcast error: " + t.getMessage());
            }
        }
    }
}
