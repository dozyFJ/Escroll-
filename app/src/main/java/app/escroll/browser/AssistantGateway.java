package app.escroll.browser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

import javax.net.ssl.HttpsURLConnection;

final class AssistantGateway {
    static final String OPENROUTER_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions";
    private static final int MAX_RESPONSE = 128 * 1024;
    private static final int MAX_TURNS = 12;

    static final class Message {
        final boolean outgoing;
        final String text;

        Message(boolean outgoing, String text) {
            this.outgoing = outgoing;
            this.text = text;
        }
    }

    private AssistantGateway() {}

    static URI endpoint(String value) {
        URI uri = URI.create(value.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getFragment() != null || uri.getRawQuery() != null) {
            throw new IllegalArgumentException("Expected an HTTPS endpoint without credentials or query");
        }
        return uri;
    }

    static JSONObject request(String model, List<Message> messages) throws JSONException {
        JSONArray conversation = new JSONArray();
        for (int i = Math.max(0, messages.size() - MAX_TURNS); i < messages.size(); i++) {
            Message message = messages.get(i);
            String text = message.text.substring(0, Math.min(message.text.length(), 4000));
            conversation.put(new JSONObject().put("role", message.outgoing ? "user" : "assistant")
                    .put("content", text));
        }
        return new JSONObject().put("model", model).put("messages", conversation).put("stream", false);
    }

    static List<String> freeModels() throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) URI.create(
                "https://openrouter.ai/api/v1/models").toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Catalog unavailable");
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > 2 * 1024 * 1024) throw new IOException("Catalog too large");
                    bytes.write(buffer, 0, count);
                }
                return parseFreeModels(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)));
            }
        } finally {
            connection.disconnect();
        }
    }

    static List<String> parseFreeModels(JSONObject catalog) throws JSONException {
        List<String> models = new ArrayList<>();
        JSONArray data = catalog.getJSONArray("data");
        for (int i = 0; i < data.length(); i++) {
            JSONObject entry = data.getJSONObject(i);
            String id = entry.optString("id");
            if (id.endsWith(":free")) models.add(id);
        }
        Collections.sort(models);
        return models;
    }

    static String reply(String url, String model, String apiKey, List<Message> messages) throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) endpoint(url).toURL().openConnection();
        if (!apiKey.isEmpty()) {
            if (!OPENROUTER_ENDPOINT.equals(url)) throw new IllegalArgumentException("Invalid OpenRouter endpoint");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
        }
        connection.setRequestMethod("POST");
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Accept", "application/json");
        connection.setDoOutput(true);
        byte[] body = request(model, messages).toString().getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            if (status == 401 && !apiKey.isEmpty()) throw new IOException("OpenRouter отклонил API-ключ.");
            if (status == 429 && !apiKey.isEmpty()) throw new IOException("OpenRouter ограничил частоту запросов.");
            if (status != 200) throw new IOException("Сервер вернул код " + status);
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_RESPONSE) throw new IOException("Ответ слишком большой");
                    bytes.write(buffer, 0, count);
                }
                JSONObject result = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                String answer = result.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content").trim();
                if (answer.isEmpty()) throw new IOException("Сервер вернул пустой ответ");
                return answer;
            }
        } finally {
            connection.disconnect();
        }
    }
}
