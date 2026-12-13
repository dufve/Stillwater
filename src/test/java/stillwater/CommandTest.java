package stillwater;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import java.util.List;

public class CommandTest {
  static final CommandDispatcher<Object> tree = new CommandDispatcher<>();

  static void expect(String typed, String... expected) {
    var input = tree.parse(typed, new Object());
    List<String> found =
        tree.getCompletionSuggestions(input).join().getList().stream()
            .map(Suggestion::getText)
            .toList();
    if (!found.equals(List.of(expected))) throw new AssertionError(typed + " -> " + found);
  }

  public static void main(String[] args) {
    LocalCommands.install(tree);
    LocalCommands.install(tree);
    expect("sti", "stillwater");
    expect(
        "stillwater ",
        "animals",
        "chunks",
        "help",
        "log",
        "packs",
        "retry",
        "seed",
        "status",
        "stop",
        "why");
    expect("stillwater log ", "debug", "normal", "quiet");
    expect("stillwater log d", "debug");
    expect("stillwater animals ", "1");
    expect("stillwater packs ", "1");
    if (LocalCommands.owns("seed")
        || LocalCommands.owns("stillwaterx")
        || !LocalCommands.owns("stillwater why")) throw new AssertionError();
    System.out.println("Command tests passed.");
  }
}
