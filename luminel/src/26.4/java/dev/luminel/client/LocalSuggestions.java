package dev.luminel.client;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.commands.suggestions.SerializableCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;

/** A client-only suggestion. Read the current light owners and backends each time the player completes a word. */
record LocalSuggestions(Supplier<Stream<String>> names) implements SerializableCustomSuggestion {
    @Override
    public Type<LocalSuggestions> type() {
        return SerializableCustomSuggestion.singletonType(this);
    }

    @Override
    public CompletableFuture<Suggestions> generate(CommandContext<? extends SuggestionContext> context,
        SuggestionsBuilder builder) {
        return SuggestionContext.suggest(names.get(), builder);
    }
}
