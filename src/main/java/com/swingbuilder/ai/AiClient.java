package com.swingbuilder.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容模式的对话接口客户端。
 * <p>
 * 用 JDK 自带的 {@link java.net.http.HttpClient}，不引入任何 HTTP 库，
 * 保证插件零外部依赖。
 * <p>
 * 只实现本项目需要的：单轮/多轮对话、阻塞调用、超时控制、错误信息提取。
 * 不做流式，因为代码生成场景一次性拿完整结果更方便做校验。
 */
public class AiClient {

    private final AiSettings settings;

    public AiClient(AiSettings settings) {
        this.settings = settings;
    }

    /** 一条对话消息 */
    public static class Message {
        public final String role;
        public final String content;

        public Message(String role, String content) {
            this.role = role;
            this.content = content;
        }

        public static Message system(String c) {
            return new Message("system", c);
        }

        public static Message user(String c) {
            return new Message("user", c);
        }

        public static Message assistant(String c) {
            return new Message("assistant", c);
        }
    }

    /** 调用结果 */
    public static class Result {
        public final boolean ok;
        public final String content;
        public final String error;

        private Result(boolean ok, String content, String error) {
            this.ok = ok;
            this.content = content;
            this.error = error;
        }

        public static Result ok(String content) {
            return new Result(true, content, null);
        }

        public static Result fail(String error) {
            return new Result(false, null, error);
        }
    }

    /**
     * 发起对话请求。该方法会阻塞，调用方应放在后台线程。
     */
    public Result chat(List<Message> messages) {
        if (!settings.isConfigured()) {
            return Result.fail("尚未配置 AI 接口。请到 设置 → 工具 → Swing Builder AI 里填写 API Key。");
        }

        String body;
        try {
            body = buildRequestBody(messages);
        } catch (Exception e) {
            return Result.fail("构造请求失败：" + e.getMessage());
        }

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(settings.chatEndpoint()))
                    .timeout(Duration.ofSeconds(settings.getTimeoutSeconds()))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("Authorization", "Bearer " + settings.getApiKey())
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            return Result.fail("接口地址不合法：" + settings.chatEndpoint());
        }

        HttpResponse<String> resp;
        try {
            resp = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.http.HttpTimeoutException e) {
            return Result.fail("请求超时（" + settings.getTimeoutSeconds()
                    + " 秒）。可以在设置里调大超时时间，或换用更快的模型。");
        } catch (java.net.ConnectException e) {
            return Result.fail("无法连接接口地址：" + settings.getBaseUrl()
                    + "\n请检查网络、代理设置，或确认地址是否写错。");
        } catch (java.net.UnknownHostException e) {
            return Result.fail("域名解析失败：" + settings.getBaseUrl());
        } catch (javax.net.ssl.SSLException e) {
            return Result.fail("SSL 握手失败：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.fail("请求被中断。");
        } catch (Exception e) {
            return Result.fail("请求失败：" + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " - " + e.getMessage()));
        }

        int code = resp.statusCode();
        String text = resp.body();

        if (code < 200 || code >= 300) {
            return Result.fail(describeHttpError(code, text));
        }

        return parseResponse(text);
    }

    // ------------------------------------------------------------ 请求构造

    private String buildRequestBody(List<Message> messages) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("model", settings.getModel());
        root.put("temperature", settings.getTemperature());
        // 不给 max_tokens，让服务端用默认值，避免不同厂商上限不一致导致报错

        List<Object> msgs = new ArrayList<>();
        for (Message m : messages) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("role", m.role);
            item.put("content", m.content);
            msgs.add(item);
        }
        root.put("messages", msgs);
        return Json.write(root);
    }

    // ------------------------------------------------------------ 响应解析

    private Result parseResponse(String text) {
        Map<String, Object> root;
        try {
            root = Json.parseObject(text);
        } catch (Json.JsonException e) {
            return Result.fail("响应不是合法 JSON：" + e.getMessage()
                    + "\n原始内容前 300 字：\n" + head(text, 300));
        }

        // 有些服务在 200 里也返回 error 字段
        Map<String, Object> err = Json.obj(root, "error");
        if (err != null) {
            String msg = Json.str(err, "message", Json.write(err));
            return Result.fail("接口返回错误：" + msg);
        }

        List<Object> choices = Json.arr(root, "choices");
        if (choices == null || choices.isEmpty()) {
            return Result.fail("响应里没有 choices 字段。原始内容前 300 字：\n" + head(text, 300));
        }

        Object first = choices.get(0);
        if (!(first instanceof Map)) {
            return Result.fail("choices 结构异常。");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> choice = (Map<String, Object>) first;
        Map<String, Object> message = Json.obj(choice, "message");
        if (message == null) {
            return Result.fail("choices[0] 里没有 message。");
        }
        String content = Json.str(message, "content", null);
        if (content == null) {
            return Result.fail("message 里没有 content。");
        }
        return Result.ok(content);
    }

    private String describeHttpError(int code, String body) {
        StringBuilder sb = new StringBuilder();
        switch (code) {
            case 400:
                sb.append("请求被拒绝（400）。通常是模型名不存在或参数不合法。");
                break;
            case 401:
                sb.append("认证失败（401）。API Key 不正确或已过期。");
                break;
            case 403:
                sb.append("无权限（403）。当前 Key 没有该模型的访问权限。");
                break;
            case 404:
                sb.append("地址不存在（404）。请检查接口地址是否包含 /v1，"
                        + "以及是否需要 /chat/completions 后缀。");
                break;
            case 429:
                sb.append("请求过于频繁或额度用尽（429）。请稍后重试。");
                break;
            case 500:
            case 502:
            case 503:
            case 504:
                sb.append("服务端错误（").append(code).append("）。请稍后重试。");
                break;
            default:
                sb.append("请求失败（").append(code).append("）。");
        }
        // 尽量把服务端的错误描述带出来，便于定位
        try {
            Map<String, Object> root = Json.parseObject(body);
            Map<String, Object> err = Json.obj(root, "error");
            if (err != null) {
                String msg = Json.str(err, "message", null);
                if (msg != null && !msg.isEmpty()) {
                    sb.append("\n\n服务端说明：").append(msg);
                }
            } else {
                String msg = Json.str(root, "message", null);
                if (msg != null && !msg.isEmpty()) {
                    sb.append("\n\n服务端说明：").append(msg);
                }
            }
        } catch (Exception ignored) {
            if (body != null && !body.isEmpty()) {
                sb.append("\n\n响应内容前 300 字：\n").append(head(body, 300));
            }
        }
        return sb.toString();
    }

    private static String head(String s, int n) {
        if (s == null) {
            return "";
        }
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    /**
     * 连通性测试：发一条极短的对话，验证地址、Key、模型名是否都正确。
     */
    public Result testConnection() {
        List<Message> msgs = new ArrayList<>();
        msgs.add(Message.user("回复两个字母：OK"));
        return chat(msgs);
    }
}