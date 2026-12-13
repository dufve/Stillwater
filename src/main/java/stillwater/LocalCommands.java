package stillwater;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.List;

public final class LocalCommands {
  static final List<String> LEVELS = List.of("quiet", "normal", "debug");

  private LocalCommands() {}

  public static boolean owns(String s) {
    return s.strip().split("\\s+", 2)[0].equalsIgnoreCase("stillwater");
  }

  private static <S> LiteralArgumentBuilder<S> literal(String name) {
    return LiteralArgumentBuilder.<S>literal(name).executes(ctx -> 1);
  }

  // Only the client uses this tree. ConnectionMixin handles submission locally.
  public static <S> void install(CommandDispatcher<S> dispatcher) {
    if (dispatcher.getRoot().getChild("stillwater") != null) return;
    LiteralArgumentBuilder<S> root = literal("stillwater");
    for (String name : List.of("help", "status", "seed", "why", "chunks", "stop", "retry")) {
      root.then(LocalCommands.<S>literal(name));
    }
    for (String name : List.of("animals", "packs")) {
      root.then(
          LocalCommands.<S>literal(name)
              .then(
                  RequiredArgumentBuilder.<S, Integer>argument(
                          "page", IntegerArgumentType.integer(1))
                      .suggests(
                          (ctx, builder) -> {
                            if (builder.getRemaining().isEmpty()) builder.suggest(1);
                            return builder.buildFuture();
                          })
                      .executes(ctx -> 1)));
    }
    LiteralArgumentBuilder<S> log = literal("log");
    for (String level : LEVELS) log.then(LocalCommands.<S>literal(level));
    dispatcher.register(root.then(log));
  }
}
