package hu.bodiadam.rpg.application;

import hu.bodiadam.rpg.api.GeminiChatClient;
import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.runtime.GameState;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
public class GameNarrator {

    private final ObjectMapper mapper;
    private final GeminiChatClient gemini;
    private final boolean enabled;

    public GameNarrator(
            ObjectMapper mapper,
            GeminiChatClient gemini,
            @Value("${game.narration.enabled:false}") boolean enabled
    ) {
        this.mapper = mapper;
        this.gemini = gemini;
        this.enabled = enabled;
    }

    public List<String> narrate(
            GameDefinition definition,
            GameState before,
            GameState after,
            List<String> outputs
    ) {
        if (!enabled || outputs.isEmpty()) {
            return outputs;
        }

        try {
            var context = mapper.createObjectNode();
            definition.initPrompt()
                    .filter(text -> !text.isBlank())
                    .ifPresent(text -> context.put("initPrompt", text));

            var scenes = context.putArray("scenes");
            if (!before.currentSceneName().equals(after.currentSceneName())) {
                scenes.add(sceneContext(definition, before));
            }
            scenes.add(sceneContext(definition, after));

            var items = context.putArray("items");
            var itemIds = new LinkedHashSet<>(before.inventory().keySet());
            itemIds.addAll(after.inventory().keySet());

            for (String id : itemIds) {
                var item = items.addObject();
                item.put("id", id);
                item.put("quantityBefore", before.inventory().getOrDefault(id, 0));
                item.put("quantityAfter", after.inventory().getOrDefault(id, 0));

                var state = after.itemStates().getOrDefault(id, before.itemStates().get(id));
                if (state != null) {
                    definition.items().definitions().stream()
                            .filter(type -> state.typeName().equals(type.name()))
                            .findFirst()
                            .map(type -> type.description())
                            .filter(text -> !text.isBlank())
                            .ifPresent(text -> item.put("description", text));
                }
            }

            var lines = context.putArray("outputs");
            outputs.forEach(lines::add);

            String response = gemini.generate(context.toString());
            var rewritten = mapper.readTree(response).path("outputs");
            if (!rewritten.isArray() || rewritten.size() != outputs.size()) {
                return outputs;
            }

            var narrated = new ArrayList<String>(outputs.size());
            for (int i = 0; i < outputs.size(); i++) {
                var line = rewritten.get(i);
                if (!line.isString()) {
                    return outputs;
                }

                String original = outputs.get(i);
                String text = line.stringValue();

                if (original.isBlank()) {
                    narrated.add(original);
                } else if (text.isBlank()) {
                    return outputs;
                } else {
                    narrated.add(text);
                }
            }
            return narrated;
        } catch (Exception exception) {
            return outputs;
        }
    }

    private ObjectNode sceneContext(GameDefinition definition, GameState snapshot) {
        String name = snapshot.currentSceneName();
        var scene = definition.world().scenes().stream()
                .filter(candidate -> name.equals(candidate.name()))
                .findFirst()
                .orElseThrow();

        var node = mapper.createObjectNode();
        node.put("name", name);

        String description = scene.description();
        if (description != null && !description.isBlank()) {
            node.put("description", description);
        }

        var actors = node.putArray("actors");
        for (var actorRef : scene.presentActors()) {
            String id = actorRef.name();
            var actor = actors.addObject();
            actor.put("id", id);

            var state = snapshot.actorStates().get(id);
            if (state != null) {
                definition.actors().definitions().stream()
                        .filter(type -> state.typeName().equals(type.name()))
                        .findFirst()
                        .map(type -> type.description())
                        .filter(text -> !text.isBlank())
                        .ifPresent(text -> actor.put("description", text));
            }
        }

        return node;
    }
}