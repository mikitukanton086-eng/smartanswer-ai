package com.smartanswer.ai;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Запросы к бесплатному ИИ Pollinations (без ключа и регистрации).
 * Ограничение бесплатного режима: один запрос примерно раз в 30 секунд с одного IP.
 */
final class AiClient {

    private static final String ENDPOINT = "https://text.pollinations.ai/openai";
    private static final String MODEL = "openai";
    private static final int MAX_HISTORY = 20;
    private static final long RETRY_DELAY_MS = 31_000;

    private static final String INSTRUCTIONS =
            "Ты — SmartAnswer AI, полезный ассистент в маленьком плавающем окне на телефоне. "
            + "Отвечай на языке пользователя, по делу и компактно. "
            + "Можно использовать **жирный**, `код` и списки, но не таблицы. "
            + "Если не уверен в ответе, так и скажи.";

    private AiClient() { }

    /** Ответ сервера: код и тело. */
    private static final class Reply {
        final int code;
        final String body;
        Reply(int code, String body) { this.code = code; this.body = body; }
    }

    /**
     * @param messagesJson JSON-массив [{"role":"user"|"assistant","text":"..."}]
     * @return JSON {"text":"..."} или {"error":"..."}
     */
    static String chat(Context ctx, String messagesJson) {
        try {
            JSONArray history = new JSONArray(messagesJson);
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system").put("content", INSTRUCTIONS));
            int start = Math.max(0, history.length() - MAX_HISTORY);
            int count = 0;
            for (int i = start; i < history.length(); i++) {
                JSONObject m = history.getJSONObject(i);
                String role = "assistant".equals(m.optString("role")) ? "assistant" : "user";
                String text = m.optString("text", "");
                if (text.isEmpty()) continue;
                messages.put(new JSONObject().put("role", role).put("content", text));
                count++;
            }
            if (count == 0) return error("Пустое сообщение.");

            JSONObject body = new JSONObject().put("model", MODEL).put("messages", messages);
            Reply r = post(body);

            // Бесплатный лимит: подождать и повторить один раз.
            if (r.code == 429 || r.code == 402) {
                Thread.sleep(RETRY_DELAY_MS);
                r = post(body);
            }
            // Если название модели поменялось — пробуем модель по умолчанию.
            if (r.code == 400 || r.code == 404) {
                body.remove("model");
                r = post(body);
            }

            if (r.code == 429 || r.code == 402) {
                return error("Бесплатный ИИ сейчас перегружен. Подождите минуту и отправьте ещё раз.");
            }
            if (r.code >= 400) {
                return error("ИИ-сервис временно недоступен (код " + r.code + "). Попробуйте позже.");
            }

            String text = extractText(r.body);
            if (text.isEmpty()) return error("ИИ вернул пустой ответ. Попробуйте ещё раз.");
            return new JSONObject().put("text", text).toString();
        } catch (java.net.UnknownHostException e) {
            return error("Нет подключения к интернету.");
        } catch (java.net.SocketTimeoutException e) {
            return error("ИИ отвечает слишком долго. Попробуйте ещё раз.");
        } catch (Exception e) {
            return error("Не удалось получить ответ. Попробуйте позже.");
        }
    }

    private static Reply post(JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(30_000);
        c.setReadTimeout(120_000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String raw = readAll(is);
        c.disconnect();
        return new Reply(code, raw);
    }

    /** Понимает ответ в формате OpenAI (choices[0].message.content) или простой текст. */
    private static String extractText(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (!trimmed.startsWith("{")) return trimmed;
        try {
            JSONObject data = new JSONObject(trimmed);
            JSONArray choices = data.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
                if (msg != null) return msg.optString("content", "").trim();
            }
            return data.optString("content", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String error(String message) {
        try {
            return new JSONObject().put("error", message).toString();
        } catch (Exception e) {
            return "{\"error\":\"Ошибка\"}";
        }
    }

    private static String readAll(InputStream is) throws java.io.IOException {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        is.close();
        return bos.toString("UTF-8");
    }
}
