package stillwater.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import stillwater.LocalCommands;
import stillwater.Session;

@Mixin(ClientPacketListener.class)
public abstract class ConnectionMixin {
  @Unique private SuggestionBox stillwater$lastTree;
  @Unique private Session stillwater$reader;

  @Inject(method = "handleLogin", at = @At("RETURN"))
  private void stillwater$login(ClientboundLoginPacket p, CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.stop();
    stillwater$reader = new Session();
  }

  @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
  private void stillwater$chunk(
      net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket p, CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.receive(p.x(), p.z());
  }

  @Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
  private void stillwater$forget(
      net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket p, CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.forget(p.pos().x(), p.pos().z());
  }

  @Inject(method = "handleAddEntity", at = @At("RETURN"))
  private void stillwater$add(ClientboundAddEntityPacket p, CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.observe(p);
  }

  @Inject(method = "tick", at = @At("RETURN"))
  private void stillwater$tick(CallbackInfo ci) {
    var tree = ((ClientPacketListener) (Object) this).commandSuggestions();
    if (tree != null && tree != SuggestionBox.EMPTY && tree != stillwater$lastTree) {
      LocalCommands.install(((CommandBoxAccessor) (Object) tree).stillwater$dispatcher());
      stillwater$lastTree = tree;
    }
    if (stillwater$reader != null) stillwater$reader.tick((ClientPacketListener) (Object) this);
  }

  @Inject(method = "handleRespawn", at = @At("RETURN"))
  private void stillwater$reset(ClientboundRespawnPacket p, CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.stop();
    stillwater$reader = new Session();
  }

  @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
  private void stillwater$command(String command, CallbackInfo ci) {
    if (!LocalCommands.owns(command)) return;
    ci.cancel();
    if (stillwater$reader != null)
      stillwater$reader.command((ClientPacketListener) (Object) this, command);
  }

  @Inject(method = "close", at = @At("HEAD"))
  private void stillwater$close(CallbackInfo ci) {
    if (stillwater$reader != null) stillwater$reader.stop();
  }
}
