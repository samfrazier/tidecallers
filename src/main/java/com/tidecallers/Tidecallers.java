package com.tidecallers;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Tidecallers implements ModInitializer {
	public static final String MOD_ID = "tidecallers";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** Saved with each coastal chunk: what the tide changed there. */
	public static final AttachmentType<TideChunkData> TIDE_DATA = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(MOD_ID, "tide"),
		builder -> builder.persistent(TideChunkData.CODEC).initializer(TideChunkData::new));

	@Override
	public void onInitialize() {
		TideContent.init();
		TideManager tides = TideManager.INSTANCE;
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> tides.onChunkLoad(level, chunk));
		ServerChunkEvents.CHUNK_UNLOAD.register(tides::onChunkUnload);
		ServerTickEvents.END_LEVEL_TICK.register(tides::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> tides.onServerStopped());
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> TideCommand.register(dispatcher));
		LOGGER.info("Tidecallers loaded: the sea will now rise and fall");
	}
}
