package stillwater;

import static net.minecraft.ChatFormatting.*;

import java.util.Locale;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

final class Chat {
  private Chat() {}

  static MutableComponent muted(String text) {
    return Component.literal(text).withStyle(GRAY);
  }

  static MutableComponent detail(String label, String details) {
    return Component.literal(label)
        .withStyle(
            style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(details))));
  }

  static MutableComponent link(String label, String args) {
    String command = "/stillwater " + args;
    return detail(label, "Click to fill in " + command)
        .withStyle(
            style -> style.withColor(AQUA).withClickEvent(new ClickEvent.SuggestCommand(command)));
  }

  static MutableComponent seed(long value, long ms) {
    String text = Long.toString(value);
    return Component.literal("Seed ")
        .append(
            detail(text, "Click to copy the seed")
                .withStyle(
                    style ->
                        style
                            .withColor(GREEN)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent.CopyToClipboard(text))))
        .append(muted(String.format(Locale.ROOT, "  %.1f s  ", ms / 1000.0)))
        .append(link("Details", "why"));
  }

  static MutableComponent help() {
    return Component.literal("Click a command, then press Enter.")
        .append(muted("\nSearch   "))
        .append(links("status", "stop", "retry"))
        .append(muted("\nResult    "))
        .append(links("seed", "why", "packs"))
        .append(muted("\nWorld    "))
        .append(links("animals", "chunks"))
        .append(muted("\nChat      "))
        .append(link("quiet", "log quiet"))
        .append("  ")
        .append(link("normal", "log normal"))
        .append("  ")
        .append(link("debug", "log debug"));
  }

  static MutableComponent links(String... names) {
    var line = Component.empty();
    for (String name : names) line.append(link(name, name)).append("  ");
    return line;
  }

  static String name(String id) {
    return id.isEmpty()
        ? "Unknown"
        : Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
  }
}
