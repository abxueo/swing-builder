package com.swingbuilder.ai;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * AI 接口配置，持久化在 IDEA 配置目录下。
 * <p>
 * 存的是 OpenAI 兼容模式的 Base URL（不含 /chat/completions），
 * 用户换服务商时只改这一项即可。
 */
@State(name = "SwingBuilderAiSettings",
        storages = @Storage("swingBuilderAi.xml"))
public class AiSettings implements PersistentStateComponent<AiSettings.State> {

    /**
 * 默认接口地址。
 * <p>
 * 开源版本不预置任何服务商地址，留空由用户自行填写。
 * 任何 OpenAI 兼容的 /v1 地址都可以用。
 */
    public static final String DEFAULT_BASE_URL = "";

    /**
     * 默认模型名。
     * <p>
     * 同样留空：不同服务商的模型名差异很大，预置一个反而会误导。
     */
    public static final String DEFAULT_MODEL = "";

    /** 设置页里展示的地址格式示例（仅作为输入提示，不作为默认值） */
    public static final String BASE_URL_HINT = "https://your-endpoint/v1";

    /** 设置页里展示的模型名示例 */
    public static final String MODEL_HINT = "例如 gpt-4o-mini / qwen-plus";

    public static class State {
        public String baseUrl = DEFAULT_BASE_URL;
        public String model = DEFAULT_MODEL;
        public String apiKey = "";
        /** 请求超时（秒） */
        public int timeoutSeconds = 120;
        /** 是否在生成后自动做语法检查 */
        public boolean autoCheckSyntax = true;
        /** 温度，越低越稳定，代码生成建议 0.2 */
        public double temperature = 0.2;
    }

    private State state = new State();

    public static AiSettings getInstance() {
        return ApplicationManager.getApplication().getService(AiSettings.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
    }

    // ------------------------------------------------------------ 便捷访问

    public String getBaseUrl() {
        String v = state.baseUrl == null ? "" : state.baseUrl.trim();
        return v.isEmpty() ? DEFAULT_BASE_URL : v;
    }

    public void setBaseUrl(String v) {
        state.baseUrl = v == null ? DEFAULT_BASE_URL : v.trim();
    }

    public String getModel() {
        String v = state.model == null ? "" : state.model.trim();
        return v.isEmpty() ? DEFAULT_MODEL : v;
    }

    public void setModel(String v) {
        state.model = v == null ? DEFAULT_MODEL : v.trim();
    }

    public String getApiKey() {
        return state.apiKey == null ? "" : state.apiKey.trim();
    }

    public void setApiKey(String v) {
        state.apiKey = v == null ? "" : v.trim();
    }

    public int getTimeoutSeconds() {
        return state.timeoutSeconds <= 0 ? 120 : state.timeoutSeconds;
    }

    public void setTimeoutSeconds(int v) {
        state.timeoutSeconds = v <= 0 ? 120 : v;
    }

    public boolean isAutoCheckSyntax() {
        return state.autoCheckSyntax;
    }

    public void setAutoCheckSyntax(boolean v) {
        state.autoCheckSyntax = v;
    }

    public double getTemperature() {
        return state.temperature;
    }

    public void setTemperature(double v) {
        state.temperature = Math.max(0, Math.min(2, v));
    }

    /** 是否已具备可用配置 */
    public boolean isConfigured() {
        return !getApiKey().isEmpty() && !getBaseUrl().isEmpty() && !getModel().isEmpty();
    }

    /** 拼出 chat completions 的完整地址，兼容用户带不带尾部斜杠 */
    public String chatEndpoint() {
        String base = getBaseUrl();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        // 用户可能已经填到 /chat/completions，避免重复拼接
        if (base.endsWith("/chat/completions")) {
            return base;
        }
        return base + "/chat/completions";
    }
}