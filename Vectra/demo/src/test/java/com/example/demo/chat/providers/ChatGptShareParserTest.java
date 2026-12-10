package com.example.demo.chat.providers;

import com.example.demo.chat.model.ImportedConversation;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;



import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatGptShareParserTest {
    private final ChatGptShareParser parser = new ChatGptShareParser();

    @Test void importsOrderedConversationFromReactFlightLoader() {
        JsonObject data = new JsonObject();
        data.addProperty("title", "Java interfaces");
        JsonObject mapping = new JsonObject();
        mapping.add("user-node", node(message("user-1", "user", "Explain interfaces", 1000)));
        mapping.add("assistant-node", node(message("assistant-1", "assistant", "They define contracts.", 1001)));
        mapping.add("placeholder-node", node(message("placeholder", "assistant", "", 1002)));
        mapping.add("duplicate-node", node(message("assistant-1", "assistant", "Duplicate", 1003)));
        JsonObject toolCall = message("tool-call", "assistant", "search(\"interfaces\")", 1004);
        toolCall.addProperty("recipient", "web");
        mapping.add("tool-node", node(toolCall));
        data.add("mapping", mapping);
        JsonArray linear = new JsonArray();
        linear.add(id("user-node")); linear.add(id("assistant-node")); linear.add(id("placeholder-node")); linear.add(id("duplicate-node")); linear.add(id("tool-node"));
        data.add("linear_conversation", linear);

        ImportedConversation conversation = parser.parse(reactFlightPage(data));

        assertEquals("Java interfaces", conversation.title());
        assertEquals(2, conversation.messages().size());
        assertEquals("user", conversation.messages().get(0).role());
        assertEquals("Explain interfaces", conversation.messages().get(0).content());
        assertEquals("assistant", conversation.messages().get(1).role());
        assertEquals("They define contracts.", conversation.messages().get(1).content());
    }

    @Test void importsOctaneTranscriptAndUsesAssistantMarkdownFallback() {
        String html = "<script id=\"octane-conversation-transcript\">{\"label\":\"Java\",\"rows\":[{\"frame\":{\"id\":\"u\",\"role\":\"user\",\"text\":\"Explain interfaces\"}},{\"frame\":{\"id\":\"a\",\"role\":\"assistant\"}}]}</script>"
                + "<script id=\"__WEB_MOBILE_DATA__\">{\"conversation\":{\"messages\":[{\"id\":\"a\",\"source\":{\"markdown\":\"```java\\ninterface X {}\\n```\"}},{\"id\":\"u\",\"content\":\"ignored\"}]}}</script>";

        ImportedConversation conversation = parser.parse(html);

        assertEquals("Java", conversation.title());
        assertEquals(2, conversation.messages().size());
        assertEquals("user", conversation.messages().get(0).role());
        assertEquals("assistant", conversation.messages().get(1).role());
        assertEquals("```java\ninterface X {}\n```", conversation.messages().get(1).content());
    }

    @Test void importsLegacyNextDataAndPreservesCodeAsMarkdown() {
        String html = "<script id=\"__NEXT_DATA__\">{\"props\":{\"pageProps\":{\"serverResponse\":{\"data\":{\"title\":\"Legacy\",\"linear_conversation\":[{\"message\":{\"id\":\"u\",\"author\":{\"role\":\"user\"},\"content\":{\"content_type\":\"text\",\"parts\":[\"Show code\"]}}},{\"message\":{\"id\":\"a\",\"author\":{\"role\":\"assistant\"},\"content\":{\"content_type\":\"code\",\"language\":\"java\",\"parts\":[\"interface X {}\"]}}}]}}}}}</script>";

        ImportedConversation conversation = parser.parse(html);

        assertEquals(2, conversation.messages().size());
        assertEquals("```java\ninterface X {}\n```", conversation.messages().get(1).content());
    }

    private String reactFlightPage(JsonObject data) {
        JsonObject response = new JsonObject(); response.add("data", data);
        JsonObject route = new JsonObject(); route.add("serverResponse", response);
        JsonObject loaderData = new JsonObject(); loaderData.add("routes/share.$shareId.($action)", route);
        JsonArray loader = new JsonArray(); loader.add("root"); loader.add("loaderData"); loader.add(loaderData);
        String chunk = "P1:" + loader;
        return "<script>window.__reactRouterContext.streamController.enqueue(" + new JsonPrimitive(chunk) + ");</script>";
    }

    private JsonObject node(JsonObject message) { JsonObject node = new JsonObject(); node.add("message", message); return node; }
    private JsonObject id(String id) { JsonObject node = new JsonObject(); node.addProperty("id", id); return node; }
    private JsonObject message(String id, String role, String body, long time) {
        JsonObject author = new JsonObject(); author.addProperty("role", role);
        JsonArray parts = new JsonArray(); parts.add(body);
        JsonObject content = new JsonObject(); content.addProperty("content_type", "text"); content.add("parts", parts);
        JsonObject message = new JsonObject(); message.addProperty("id", id); message.add("author", author); message.add("content", content); message.addProperty("create_time", time);
        return message;
    }
}
