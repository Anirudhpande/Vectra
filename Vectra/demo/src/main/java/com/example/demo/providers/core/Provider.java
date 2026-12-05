
package com.example.demo.providers.core;

import com.example.demo.chat.service.Modelnfo;
import com.example.demo.credentials.model.API;
import com.example.demo.chat.model.Message;

import java.util.List;
import java.util.stream.Collectors;

public interface Provider {

    List<String> getModels(API api) throws Exception;

    ProviderResponse sendRequest();

    ProviderResponse sendRequest(
            API api,
            String selectedModel,
            List<Message> messages
    ) throws Exception;

    default int getMaxImagesPerRequest(String selectedModel) {
        return Integer.MAX_VALUE;
    }

    default ProviderResponse sendMultimodalRequest(
            API api,
            String selectedModel,
            List<ProviderMessage> messages
    ) throws Exception {

        boolean containsImages = messages.stream()
                .flatMap(message -> message.content().stream())
                .anyMatch(part ->
                        part instanceof ProviderMessage.ImagePart
                );

        if (containsImages) {
            throw new UnsupportedOperationException(
                    "Image input is not implemented for this provider"
            );
        }

        List<Message> textMessages = messages.stream()
                .map(message -> new Message(
                        message.role(),
                        message.content().stream()
                                .filter(part ->
                                        part instanceof ProviderMessage.TextPart
                                )
                                .map(part ->
                                        ((ProviderMessage.TextPart) part).text()
                                )
                                .collect(Collectors.joining("\n"))
                ))
                .toList();

        return sendRequest(api, selectedModel, textMessages);
    }

    Modelnfo getModelInfo(
            API api,
            String modelId
    ) throws Exception;
}
