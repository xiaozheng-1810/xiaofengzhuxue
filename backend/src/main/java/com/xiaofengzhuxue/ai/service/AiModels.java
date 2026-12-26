package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.ai.dto.AiDto.Channel;
import java.time.Duration;
import java.util.Map;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class AiModels {
    private final String remoteModel;
    private final String localModel;
    final String embeddingName;
    final int dimension;
    final EmbeddingModel embeddings;
    final EmbeddingModel indexEmbeddings;
    private final OpenAiChatModel remote;
    private final OpenAiChatModel local;

    public AiModels(@Value("${app.ai.remote-url}") String remoteUrl, @Value("${app.ai.remote-key}") String key,
                    @Value("${app.ai.remote-model}") String remoteModel, @Value("${app.ai.ollama-url}") String localUrl,
                    @Value("${app.ai.local-model}") String localModel, @Value("${app.ai.local-enabled}") boolean enabled,
                    @Value("${app.ai.embedding-model}") String embedding, @Value("${app.ai.dimension}") int dimension,
                    @Value("${app.ai.ollama-index-read-timeout-seconds:90}") long indexReadTimeoutSeconds) {
        this.remoteModel = remoteModel;
        this.localModel = localModel;
        this.embeddingName = embedding;
        this.dimension = dimension;
        if (indexReadTimeoutSeconds < 1) throw new IllegalArgumentException("Ollama index read timeout must be positive");
        var ollama = ollamaApi(localUrl, 15);
        embeddings = embeddingModel(ollama, embedding);
        indexEmbeddings = embeddingModel(ollamaApi(localUrl, indexReadTimeoutSeconds), embedding);
        local = enabled ? model(ollama, localModel, false) : null;
        remote = key.isBlank() ? null : model(OpenAiApi.builder().baseUrl(remoteUrl)
                .completionsPath("/chat/completions").apiKey(key).build(), remoteModel, true);
    }

    private static OpenAiApi ollamaApi(String url, long readTimeoutSeconds) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));
        return OpenAiApi.builder().baseUrl(url).apiKey("ollama")
                .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
    }

    private static EmbeddingModel embeddingModel(OpenAiApi api, String name) {
        return new OpenAiEmbeddingModel(api, MetadataMode.NONE,
                OpenAiEmbeddingOptions.builder().model(name).build(), RetryTemplate.builder().maxAttempts(1).build());
    }

    private static OpenAiChatModel model(OpenAiApi api, String name, boolean remote) {
        var options = OpenAiChatOptions.builder().model(name).internalToolExecutionEnabled(false).maxTokens(450);
        if (remote) options.extraBody(Map.of("thinking", Map.of("type", "disabled")));
        else options.reasoningEffort("none").temperature(0.0);
        return OpenAiChatModel.builder().openAiApi(api).defaultOptions(options.build())
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
    }

    OpenAiChatModel chat(Channel channel) { return channel == Channel.REMOTE ? remote : local; }
    String name(Channel channel) { return channel == Channel.REMOTE ? remoteModel : localModel; }
}
