package com.falisk.deepseekcompanion;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DeepSeekRepository {
    private static final String PREFS = "deepseek_companion_prefs";
    private static final String API_BASE = "https://chat.deepseek.com/api/v0";
    private static volatile DeepSeekRepository instance;

    private final Context appCtx;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<String> logs = new ArrayList<>();

    private volatile boolean hookAlive = false;
    private volatile long lastHookTs = 0L;
    private volatile String bearerToken = "";
    private volatile String userAgent = "DeepSeek/2.10.0 Android";
    private volatile String cookie = "";
    private volatile String xClientPlatform = "android";
    private volatile String xClientVersion = "2.10.0";
    private volatile String xClientLocale = "ru_RU";
    private volatile String xClientBundleId = "com.deepseek.chat";
    private volatile String watchModel = "";
    private volatile boolean watchFromDeviceInfo = false;
    private volatile String lang = "en";

    private volatile String activeChatId = "";
    private volatile String activeChatTitle = "";
    private volatile String lastMessageId = "";
    private volatile boolean isGenerating = false;
    private volatile boolean thinkingEnabled = false;
    private volatile boolean searchEnabled = false;
    private volatile String lastError = "";
    private volatile boolean hasOlderMessages = false;
    private volatile boolean hasMoreChats = false;
    private final List<JSONObject> chats = new ArrayList<>();
    private final List<JSONObject> messages = new ArrayList<>();

    private DeepSeekRepository(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadSaved();
    }

    public static DeepSeekRepository get(Context ctx) {
        if (instance == null) {
            synchronized (DeepSeekRepository.class) {
                if (instance == null) {
                    instance = new DeepSeekRepository(ctx);
                }
            }
        }
        return instance;
    }

    private String detectInstalledDeepSeekVersion() {
        try {
            String vn = appCtx.getPackageManager().getPackageInfo("com.deepseek.chat", 0).versionName;
            if (vn != null && !vn.trim().isEmpty()) return vn.trim();
        } catch (Throwable ignored) {}
        return "2.10.0";
    }

    private void loadSaved() {
        bearerToken = prefs.getString("bearer_token", "");
        userAgent = prefs.getString("user_agent", "DeepSeek/2.10.0 Android");
        cookie = prefs.getString("cookie", "");
        xClientPlatform = prefs.getString("x_client_platform", "android");
        xClientVersion = prefs.getString("x_client_version", "");
        if (xClientVersion.isEmpty() || "1.0.0".equals(xClientVersion)) {
            xClientVersion = detectInstalledDeepSeekVersion();
        }
        userAgent = "DeepSeek/" + xClientVersion + " Android";
        xClientLocale = prefs.getString("x_client_locale", "ru_RU");
        xClientBundleId = prefs.getString("x_client_bundle_id", "com.deepseek.chat");
        lastHookTs = prefs.getLong("last_hook_ts", 0L);
        hookAlive = !bearerToken.isEmpty() || lastHookTs > 0L;
        lang = prefs.getString("app_lang", "en");
        watchModel = prefs.getString("watch_model", "");
        if ("ap".equalsIgnoreCase(watchModel) || watchModel.length() < 4) watchModel = "";
    }

    public synchronized void log(String msg) {
        if (logs.size() >= 40) logs.remove(0);
        logs.add(msg);
    }

    public synchronized String getDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("Model: ").append(watchModel).append("\n");
        sb.append("Service: ").append(KeepAliveService.isRunning()).append("\n");
        sb.append("LSPosed Alive: ").append(hookAlive).append(", HasToken: ").append(!bearerToken.isEmpty()).append("\n");
        sb.append("Chats: ").append(chats.size()).append(", Active: ").append(activeChatId).append("\n");
        sb.append("LastError: ").append(lastError).append("\n--- Logs ---\n");
        for (String l : logs) sb.append(l).append("\n");
        return sb.toString();
    }

    public void updateHookContextFromJson(String body) {
        try {
            JSONObject obj = new JSONObject(body);
            boolean alive = obj.optBoolean("hook_alive", true);
            long ts = obj.optLong("timestamp", System.currentTimeMillis());
            String token = obj.optString("bearer_token", "");
            Bundle b = new Bundle();
            JSONObject hdrs = obj.optJSONObject("headers");
            if (hdrs != null) {
                java.util.Iterator<String> it = hdrs.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    b.putString(k, hdrs.optString(k, ""));
                }
            }
            String dbg = obj.optString("debug", "");
            log("Hook ping alive=" + alive + " hasTok=" + !token.isEmpty() + (dbg.isEmpty() ? "" : " " + dbg));
            updateHookContext(alive, ts, token, b);
            notifyUi();
        } catch (Throwable t) {
            log("hook json err: " + t.getMessage());
        }
    }

    public void updateHookContext(boolean alive, long ts, String token, Bundle headers) {
        if (alive) hookAlive = true;
        if (ts > 0) lastHookTs = ts;
        SharedPreferences.Editor ed = prefs.edit().putLong("last_hook_ts", lastHookTs);
        if (token != null && !token.isEmpty()) {
            boolean isNew = !token.equals(bearerToken);
            bearerToken = token;
            if ("NO_TOKEN".equals(lastError)) lastError = "";
            ed.putString("bearer_token", token);
            if (isNew) {
                log("Captured token (len=" + token.length() + ")");
            }
        }
        if (headers != null) {
            putIfPresent(headers, "user-agent", "user_agent", ed);
            putIfPresent(headers, "cookie", "cookie", ed);
            putIfPresent(headers, "x-client-platform", "x_client_platform", ed);
            putIfPresent(headers, "x-client-version", "x_client_version", ed);
            putIfPresent(headers, "x-client-locale", "x_client_locale", ed);
            putIfPresent(headers, "x-client-bundle-id", "x_client_bundle_id", ed);
            userAgent = prefs.getString("user_agent", userAgent);
            cookie = prefs.getString("cookie", cookie);
            xClientPlatform = prefs.getString("x_client_platform", xClientPlatform);
            xClientVersion = prefs.getString("x_client_version", xClientVersion);
            xClientLocale = prefs.getString("x_client_locale", xClientLocale);
            xClientBundleId = prefs.getString("x_client_bundle_id", xClientBundleId);
        }
        ed.apply();
        if (!bearerToken.isEmpty() && chats.isEmpty()) {
            refreshChatsAsync();
        }
    }

    private void putIfPresent(Bundle b, String bKey, String pKey, SharedPreferences.Editor ed) {
        String v = b.getString(bKey);
        if (v != null && !v.isEmpty()) ed.putString(pKey, v);
    }

    public boolean isHookAlive() { return hookAlive || lastHookTs > 0L || !bearerToken.isEmpty(); }
    public boolean isHookReady() { return !bearerToken.isEmpty(); }
    public boolean hasToken() { return !bearerToken.isEmpty(); }
    public String getWatchModel() {
        return watchModel != null ? watchModel : "";
    }

    public void detectWatchModel(Context ctx) {
        if (watchFromDeviceInfo && !watchModel.isEmpty()) return;
        try {
            BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm == null) return;
            List<BluetoothDevice> candidates = new ArrayList<>();
            try {
                List<BluetoothDevice> gatt = bm.getConnectedDevices(BluetoothProfile.GATT);
                if (gatt != null) candidates.addAll(gatt);
            } catch (Throwable ignored) {}
            try {
                BluetoothAdapter adapter = bm.getAdapter();
                if (adapter != null && adapter.getBondedDevices() != null) {
                    candidates.addAll(adapter.getBondedDevices());
                }
            } catch (Throwable ignored) {}

            for (BluetoothDevice dev : candidates) {
                if (dev == null) continue;
                String name = null;
                try { name = dev.getName(); } catch (Throwable ignored) {}
                if (name == null || name.trim().isEmpty()) continue;
                if (isWatchDevice(dev, name)) {
                    watchModel = name.trim();
                    prefs.edit().putString("watch_model", watchModel).apply();
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private boolean isWatchDevice(BluetoothDevice dev, String rawName) {
        String low = rawName.toLowerCase();
        String[] exclude = {"buds", "earphone", "earbud", "airpods", "headphone", "headset",
                "speaker", "jbl", "sony", "wh-", "wf-", "mouse", "keyboard", "car", "tv", "audio"};
        for (String ex : exclude) {
            if (low.contains(ex)) return false;
        }
        try {
            BluetoothClass bc = dev.getBluetoothClass();
            if (bc != null) {
                int major = bc.getMajorDeviceClass();
                if (major == BluetoothClass.Device.Major.AUDIO_VIDEO
                        || major == BluetoothClass.Device.Major.PERIPHERAL
                        || major == BluetoothClass.Device.Major.COMPUTER) {
                    return false;
                }
            }
        } catch (Throwable ignored) {}
        String[] include = {"band", "watch", "miband", "amazfit", "redmi", "xiaomi", "bip", "gts", "gtr", "t-rex"};
        for (String inc : include) {
            if (low.contains(inc)) return true;
        }
        return false;
    }
    public int getChatCount() { synchronized (this) { return chats.size(); } }
    public String getActiveChatTitle() { return activeChatTitle; }
    public String getLastError() {
        if ("NO_TOKEN".equals(lastError)) {
            return "en".equals(lang) ? "No token (open DeepSeek)" : "Нет токена (откройте DeepSeek)";
        }
        return lastError;
    }

    public String getLang() { return lang; }
    public void setLang(String l) {
        this.lang = "en".equals(l) ? "en" : "ru";
        prefs.edit().putString("app_lang", this.lang).apply();
    }

    public String handleCommand(String body) {
        try {
            JSONObject cmd = new JSONObject(body);
            String action = cmd.optString("action", "");
            if ("DEVICE_INFO".equals(action)) {
                String m = cmd.optString("model", "").trim();
                if (!m.isEmpty() && m.length() >= 4 && !"ap".equalsIgnoreCase(m) && watchModel.isEmpty()) {
                    watchModel = m;
                    watchFromDeviceInfo = true;
                    prefs.edit().putString("watch_model", m).apply();
                    notifyUi();
                }
            } else if ("SET_LANG".equals(action)) {
                setLang(cmd.optString("lang", "ru"));
                notifyUi();
            } else if ("SET_MODES".equals(action)) {
                thinkingEnabled = cmd.optBoolean("thinkingEnabled", thinkingEnabled);
                searchEnabled = cmd.optBoolean("searchEnabled", searchEnabled);
                notifyUi();
            } else if ("REFRESH_CHATS".equals(action)) {
                refreshChatsAsync();
            } else if ("SELECT_CHAT".equals(action)) {
                String cid = cmd.optString("chatId", "");
                if (!cid.isEmpty()) {
                    selectChatAsync(cid);
                }
            } else if ("SEND_MESSAGE".equals(action)) {
                String cid = cmd.optString("chatId", activeChatId);
                String text = cmd.optString("text", "").trim();
                if (!text.isEmpty()) {
                    sendMessageAsync(cid, text, false);
                }
            } else if ("PREPARE_NEW_CHAT".equals(action)) {
                synchronized (this) {
                    activeChatId = "";
                    activeChatTitle = "";
                    lastMessageId = "";
                    messages.clear();
                    hasOlderMessages = false;
                    lastError = "";
                }
                notifyUi();
            } else if ("NEW_CHAT".equals(action)) {
                String text = cmd.optString("text", "").trim();
                if (!text.isEmpty()) {
                    sendMessageAsync("", text, true);
                }
            }
        } catch (Throwable t) {
            log("cmd error: " + t.getMessage());
        }
        return buildStateJson();
    }

    public synchronized String buildStateJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("connected", true);
            root.put("lsposedReady", isHookReady());
            root.put("hasToken", hasToken());
            root.put("lang", lang);
            root.put("activeChatId", activeChatId);
            root.put("activeChatTitle", activeChatTitle);
            root.put("isGenerating", isGenerating);
            root.put("hasOlderMessages", hasOlderMessages);
            root.put("hasMoreChats", hasMoreChats);
            root.put("thinkingEnabled", thinkingEnabled);
            root.put("searchEnabled", searchEnabled);
            root.put("error", getLastError());
            root.put("lang", lang);

            JSONArray chatArr = new JSONArray();
            for (int i = 0; i < Math.min(15, chats.size()); i++) {
                chatArr.put(chats.get(i));
            }
            root.put("chats", chatArr);

            JSONArray msgArr = new JSONArray();
            for (JSONObject m : messages) {
                msgArr.put(m);
            }
            root.put("messages", msgArr);
            return root.toString();
        } catch (Throwable t) {
            return "{\"connected\":true,\"lsposedReady\":false,\"chats\":[],\"messages\":[]}";
        }
    }

    public void refreshChatsAsync() {
        executor.submit(() -> {
            if (bearerToken.isEmpty()) {
                lastError = "NO_TOKEN";
                notifyUi();
                return;
            }
            try {
                String resp = httpRequest("GET", API_BASE + "/chat_session/fetch_page?count=16", null);
                JSONObject json = new JSONObject(resp);
                JSONObject data = json.optJSONObject("data");
                JSONObject biz = data != null && data.has("biz_data") ? data.optJSONObject("biz_data") : data;
                JSONArray arr = biz != null ? biz.optJSONArray("chat_sessions") : null;
                if (arr == null && json.has("chat_sessions")) arr = json.optJSONArray("chat_sessions");
                if (arr != null) {
                    List<JSONObject> parsed = new ArrayList<>();
                    boolean apiHasMore = (biz != null && biz.optBoolean("has_more", false)) || (data != null && data.optBoolean("has_more", false));
                    hasMoreChats = apiHasMore || arr.length() > 15;
                    for (int i = 0; i < Math.min(15, arr.length()); i++) {
                        JSONObject item = arr.optJSONObject(i);
                        if (item == null) continue;
                        JSONObject c = new JSONObject();
                        c.put("id", item.optString("id", ""));
                        c.put("title", item.optString("title", ""));
                        c.put("updatedAt", item.optLong("updated_at", 0L));
                        parsed.add(c);
                    }
                    synchronized (this) {
                        chats.clear();
                        chats.addAll(parsed);
                        lastError = "";
                    }
                    log("Synced " + parsed.size() + " chats (more=" + hasMoreChats + ", arr=" + arr.length() + ")");
                } else {
                    int apiCode = json.optInt("code", -1);
                    if (apiCode == 40003) {
                        bearerToken = "";
                        prefs.edit().remove("bearer_token").apply();
                        lastError = "NO_TOKEN";
                    } else {
                        lastError = "API " + apiCode + ": " + json.optString("msg", "");
                    }
                    log("fetch_page no arr: " + resp.substring(0, Math.min(140, resp.length())));
                }
            } catch (Throwable t) {
                lastError = "Sync err: " + t.getMessage();
                log(lastError);
            }
            notifyUi();
        });
    }

    public void selectChatAsync(String chatId) {
        synchronized (this) {
            if (!chatId.equals(activeChatId)) {
                messages.clear();
                hasOlderMessages = false;
                lastMessageId = "";
                lastError = "";
            }
            activeChatId = chatId;
        }
        synchronized (this) {
            for (JSONObject c : chats) {
                if (chatId.equals(c.optString("id"))) {
                    activeChatTitle = c.optString("title", "");
                    break;
                }
            }
        }
        executor.submit(() -> fetchHistorySync(chatId));
    }

    private void fetchHistorySync(String chatId) {
        if (bearerToken.isEmpty() || chatId.isEmpty()) return;
        try {
            String resp = httpRequest("GET", API_BASE + "/chat/history_messages?chat_session_id=" + chatId, null);
            log("hist resp len=" + resp.length());
            JSONObject json = new JSONObject(resp);
            JSONObject data = json.optJSONObject("data");
            JSONObject biz = data != null && data.has("biz_data") ? data.optJSONObject("biz_data") : data;
            JSONArray arr = biz != null ? biz.optJSONArray("chat_messages") : null;
            if (arr == null && json.has("chat_messages")) arr = json.optJSONArray("chat_messages");
            if (arr != null) {
                List<JSONObject> all = new ArrayList<>();
                String lastId = "";
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject m = arr.optJSONObject(i);
                    if (m == null) continue;
                    String role = m.optString("role", "").toUpperCase();
                    String content = extractMessageContent(m);
                    String mid = m.optString("message_id", String.valueOf(i));
                    int searchCount = extractSearchCount(m);
                    int fileCount = extractFileCount(m);
                    lastId = mid;
                    JSONObject out = new JSONObject();
                    out.put("id", mid);
                    out.put("role", "USER".equals(role) ? "user" : "assistant");
                    out.put("content", content);
                    out.put("searchCount", searchCount);
                    out.put("fileCount", fileCount);
                    all.add(out);
                }
                List<JSONObject> filtered = limitTwoPlusTwo(all);
                if (!filtered.isEmpty()) {
                    synchronized (this) {
                        if (chatId.equals(activeChatId)) {
                            messages.clear();
                            messages.addAll(filtered);
                            lastMessageId = lastId;
                            lastError = "";
                        }
                    }
                }
                log("Loaded " + filtered.size() + " msgs for " + chatId);
            }
        } catch (Throwable t) {
            lastError = "History err: " + t.getMessage();
            log(lastError);
        }
        notifyUi();
    }

    private void sendMessageAsync(String chatId, String text, boolean createNew) {
        executor.submit(() -> {
            if (bearerToken.isEmpty()) {
                lastError = "NO_TOKEN";
                notifyUi();
                return;
            }
            isGenerating = true;
            lastError = "";
            String targetChat = chatId;
            try {
                if (createNew || targetChat.isEmpty()) {
                    String createResp = httpRequest("POST", API_BASE + "/chat_session/create", "{\"agent\":\"chat\"}");
                    JSONObject cj = new JSONObject(createResp);
                    JSONObject cd = cj.optJSONObject("data");
                    JSONObject cb = cd != null && cd.has("biz_data") ? cd.optJSONObject("biz_data") : cd;
                    if (cb != null) {
                        targetChat = cb.optString("id", "");
                        if (targetChat.isEmpty()) targetChat = cb.optString("chat_session_id", "");
                        if (targetChat.isEmpty() && cb.has("chat_session")) {
                            JSONObject cs = cb.optJSONObject("chat_session");
                            if (cs != null) targetChat = cs.optString("id", "");
                        }
                    }
                    if (targetChat.isEmpty()) {
                        log("create_chat resp: " + createResp.substring(0, Math.min(180, createResp.length())));
                        throw new RuntimeException("Create chat failed");
                    }
                    activeChatId = targetChat;
                    activeChatTitle = text.length() > 24 ? text.substring(0, 24) : text;
                    lastMessageId = "";
                    synchronized (this) {
                        messages.clear();
                    }
                }

                JSONObject userMsg = new JSONObject();
                userMsg.put("id", "local_u_" + System.currentTimeMillis());
                userMsg.put("role", "user");
                userMsg.put("content", cleanContent(text));

                JSONObject aiMsg = new JSONObject();
                aiMsg.put("id", "local_a_" + System.currentTimeMillis());
                aiMsg.put("role", "assistant");
                aiMsg.put("content", "...");

                synchronized (this) {
                    List<JSONObject> combined = new ArrayList<>(messages);
                    combined.add(userMsg);
                    combined.add(aiMsg);
                    messages.clear();
                    messages.addAll(limitTwoPlusTwo(combined));
                }
                notifyUi();

                JSONObject body = new JSONObject();
                body.put("chat_session_id", targetChat);
                if (!lastMessageId.isEmpty()) {
                    try { body.put("parent_message_id", Long.parseLong(lastMessageId)); }
                    catch (NumberFormatException nfe) { body.put("parent_message_id", JSONObject.NULL); }
                } else {
                    body.put("parent_message_id", JSONObject.NULL);
                }
                body.put("prompt", text);
                body.put("ref_file_ids", new JSONArray());
                body.put("thinking_enabled", thinkingEnabled);
                body.put("search_enabled", searchEnabled);

                StringBuilder fullAnswer = new StringBuilder();
                log("Sending msg to " + targetChat);
                String powHeader = solvePowChallenge();
                log("PoW len=" + powHeader.length());
                streamCompletion(body.toString(), powHeader, fullAnswer, aiMsg);
                fetchHistorySync(targetChat);
                refreshChatsAsync();
            } catch (Throwable t) {
                lastError = "Send err: " + t.getMessage();
                log(lastError);
            } finally {
                isGenerating = false;
                notifyUi();
            }
        });
    }

    private String solvePowChallenge() {
        try {
            String chResp = httpRequest("POST", API_BASE + "/chat/create_pow_challenge", "{\"target_path\":\"/api/v0/chat/completion\"}");
            JSONObject cj = new JSONObject(chResp);
            JSONObject cd = cj.optJSONObject("data");
            JSONObject cb = cd != null && cd.has("biz_data") ? cd.optJSONObject("biz_data") : cd;
            JSONObject ch = cb != null && cb.has("challenge") ? cb.optJSONObject("challenge") : cb;
            if (ch == null) return "";
            String challenge = ch.optString("challenge", "");
            String salt = ch.optString("salt", "");
            String sig = ch.optString("signature", "");
            long expireAt = ch.optLong("expire_at", 0L);
            long diff = ch.optLong("difficulty", 144000L);
            String algo = ch.optString("algorithm", "DeepSeekHashV1");
            String targetPath = ch.optString("target_path", "/api/v0/chat/completion");
            String prefix = salt + "_" + expireAt + "_";
            long answer = com.deepseek.crypto.PowCalculator.INSTANCE.calculate(prefix, challenge, diff);
            JSONObject powOut = new JSONObject();
            powOut.put("algorithm", algo);
            powOut.put("challenge", challenge);
            powOut.put("salt", salt);
            powOut.put("answer", answer);
            powOut.put("signature", sig);
            powOut.put("target_path", targetPath);
            return Base64.encodeToString(powOut.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        } catch (Throwable t) {
            log("PoW err: " + t.getMessage());
            return "";
        }
    }

    private void streamCompletion(String jsonBody, String powHeader, StringBuilder acc, JSONObject aiMsg) throws Exception {
        HttpURLConnection conn = openConn("POST", API_BASE + "/chat/completion");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "text/event-stream");
        if (powHeader != null && !powHeader.isEmpty()) conn.setRequestProperty("x-ds-pow-response", powHeader);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (code >= 400) {
            String err = readAll(is);
            throw new RuntimeException("HTTP " + code + " " + err);
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if ("[DONE]".equals(data) || data.isEmpty()) continue;
                try {
                    JSONObject obj = new JSONObject(data);
                    String chunk = extractDelta(obj);
                    if (!chunk.isEmpty()) {
                        acc.append(chunk);
                        synchronized (this) {
                            aiMsg.put("content", cleanContent(acc.toString()));
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    private String extractDelta(JSONObject obj) {
        if (obj.has("v") && obj.opt("v") instanceof String) {
            return obj.optString("v", "");
        }
        JSONArray choices = obj.optJSONArray("choices");
        if (choices != null && choices.length() > 0) {
            JSONObject c0 = choices.optJSONObject(0);
            if (c0 != null) {
                JSONObject delta = c0.optJSONObject("delta");
                if (delta != null) return delta.optString("content", "");
            }
        }
        return "";
    }

    private List<JSONObject> limitTwoPlusTwo(List<JSONObject> all) {
        List<String> uIds = new ArrayList<>();
        List<String> aIds = new ArrayList<>();
        for (JSONObject m : all) {
            if ("user".equals(m.optString("role"))) uIds.add(m.optString("id"));
            else aIds.add(m.optString("id"));
        }
        Set<String> keepU = new HashSet<>(uIds.subList(Math.max(0, uIds.size() - 3), uIds.size()));
        Set<String> keepA = new HashSet<>(aIds.subList(Math.max(0, aIds.size() - 3), aIds.size()));
        List<JSONObject> res = new ArrayList<>();
        for (JSONObject m : all) {
            String id = m.optString("id");
            if ("user".equals(m.optString("role")) ? keepU.contains(id) : keepA.contains(id)) {
                res.add(m);
            }
        }
        hasOlderMessages = all.size() > res.size();
        return res;
    }

    private String extractMessageContent(JSONObject m) {
        String direct = m.optString("content", "");
        if (direct != null && !direct.trim().isEmpty()) {
            return cleanContent(direct);
        }
        StringBuilder sb = new StringBuilder();
        JSONArray frags = m.optJSONArray("fragments");
        if (frags != null) {
            for (int i = 0; i < frags.length(); i++) {
                JSONObject f = frags.optJSONObject(i);
                if (f == null) continue;
                String ftype = f.optString("type", "").toUpperCase();
                if ("SEARCH".equals(ftype) || "THINK".equals(ftype)) continue;
                String fc = f.optString("content", "");
                if (!fc.trim().isEmpty()) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(fc);
                }
            }
            if (sb.length() == 0) {
                for (int i = 0; i < frags.length(); i++) {
                    JSONObject f = frags.optJSONObject(i);
                    if (f == null) continue;
                    String fc = f.optString("content", "");
                    if (!fc.trim().isEmpty()) {
                        if (sb.length() > 0) sb.append("\n");
                        sb.append(fc);
                    }
                }
            }
        }
        return cleanContent(sb.toString());
    }

    private int extractSearchCount(JSONObject m) {
        int count = 0;
        JSONArray sr = m.optJSONArray("search_results");
        if (sr != null) count += sr.length();
        JSONArray frags = m.optJSONArray("fragments");
        if (frags != null) {
            for (int i = 0; i < frags.length(); i++) {
                JSONObject f = frags.optJSONObject(i);
                if (f != null && "SEARCH".equalsIgnoreCase(f.optString("type", ""))) {
                    JSONArray res = f.optJSONArray("results");
                    if (res == null) res = f.optJSONArray("search_results");
                    if (res != null) count += res.length();
                }
            }
        }
        return count;
    }

    private int extractFileCount(JSONObject m) {
        int count = 0;
        JSONArray files = m.optJSONArray("files");
        if (files != null) count += files.length();
        JSONArray atts = m.optJSONArray("attachments");
        if (atts != null) count += atts.length();
        JSONArray frags = m.optJSONArray("fragments");
        if (frags != null) {
            for (int i = 0; i < frags.length(); i++) {
                JSONObject f = frags.optJSONObject(i);
                if (f == null) continue;
                String ft = f.optString("type", "").toUpperCase();
                if ("FILE".equals(ft) || "FILES".equals(ft) || "IMAGE".equals(ft) || "ATTACHMENT".equals(ft)) {
                    JSONArray ff = f.optJSONArray("files");
                    count += (ff != null && ff.length() > 0) ? ff.length() : 1;
                }
            }
        }
        return count;
    }

    private String cleanContent(String raw) {
        if (raw == null) return "";
        String s = raw.replace("**", "").replace("### ", "").replace("## ", "").trim();
        if (s.length() > 600) s = s.substring(0, 600) + "...";
        return s;
    }

    private HttpURLConnection openConn(String method, String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
        conn.setRequestProperty("User-Agent", userAgent);
        conn.setRequestProperty("x-client-platform", xClientPlatform);
        conn.setRequestProperty("x-client-version", xClientVersion);
        conn.setRequestProperty("x-client-locale", xClientLocale);
        conn.setRequestProperty("x-client-bundle-id", xClientBundleId);
        if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
        return conn;
    }

    private String httpRequest(String method, String urlStr, String body) throws Exception {
        HttpURLConnection conn = openConn(method, urlStr);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String resp = readAll(is);
        if (code >= 400) throw new RuntimeException("HTTP " + code);
        return resp;
    }

    private String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private void notifyUi() {
        Intent i = new Intent(HookReceiver.ACTION_STATE_CHANGED);
        i.setPackage(appCtx.getPackageName());
        appCtx.sendBroadcast(i);
    }
}
