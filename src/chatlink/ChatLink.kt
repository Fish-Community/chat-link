package chatlink

import arc.*
import arc.graphics.*
import arc.util.*
import arc.util.Timer
import club.minnced.discord.webhook.*
import club.minnced.discord.webhook.external.*
import club.minnced.discord.webhook.send.*
import dev.minn.jda.ktx.coroutines.*
import dev.minn.jda.ktx.events.*
import dev.minn.jda.ktx.interactions.commands.*
import dev.minn.jda.ktx.interactions.components.*
import dev.minn.jda.ktx.messages.*
import kotlinx.coroutines.*
import mindustry.*
import mindustry.game.*
import mindustry.game.EventType.*
import mindustry.gen.*
import mindustry.net.Administration.*
import net.dv8tion.jda.api.*
import net.dv8tion.jda.api.entities.*
import net.dv8tion.jda.api.entities.Message.*
import net.dv8tion.jda.api.entities.channel.attribute.*
import net.dv8tion.jda.api.entities.channel.concrete.*
import net.dv8tion.jda.api.events.message.*
import net.dv8tion.jda.api.utils.FileUpload
import java.util.*
import kotlin.time.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds


class ChatLink(
	val jda: JDA,
	val webhookClient: JDAWebhookClient,
	val channel: TextChannel,
	val adminLogChannel: TextChannel?,
) {

	init {
		sendServerMessage("__Server started__")

		Core.app.addListener(object : ApplicationListener {
			override fun dispose() {
				sendServerMessage("__Server stopped__")
				//Since we are queueing a message and then immediately calling shutdownNow(),
				//this message may not make it through (in the admin log)
				//that's fine, it's not worth making the server wait just to send a message
				ignoreExceptions { webhookClient.close() }
				ignoreExceptions { jda.shutdownNow() }
				ignoreExceptions { jda.httpClient.connectionPool.evictAll() }
				ignoreExceptions { jda.httpClient.dispatcher.executorService.shutdown() }
			}
		})

		Events.on(PlayerChatEvent::class.java) { e ->
			val cleanedMessage = removeFoosChars(e.message).trim()
			if(shouldLogMessage(e.player, e.message, cleanedMessage)){
				sendAdminLogMessage(formatAdminLogMessage(e.player, cleanedMessage))
				val discordMessage = messageToDiscord(cleanedMessage)
				if(shouldPublishMessage(e.player, cleanedMessage, discordMessage)){
					val unit: mindustry.gen.Unit? = e.player.unit()
					sendWebhookMessage(
						nameToDiscordName(e.player.plainName()),
						"${mindustryAssetsUrl.string()}assets-raw/sprites/ui/unit-${unit?.type?.name ?: "alpha"}-ui.png",
						discordMessage,
						defaultAllowedMentionsW
					)
				}
			}
		}

		Timer.schedule({
			if(Clock.System.now() - Instant.fromEpochSeconds(Core.settings.getLong("chat-link-last-updated", 0), 0) > 1.hours){
				updateSlashCommands()
				Core.settings.put("chat-link-last-updated", Clock.System.now().epochSeconds)
			}
		}, 10f)
		slashCommandHandlers()


		Events.on(PlayerJoin::class.java) { e ->
			sendServerMessage("Player **${nameToDiscordMessage(e.player.plainName())}** joined.")
			sendAdminLogMessage("`${e.player.uuid()}` **${nameToDiscordMessage(e.player.plainName())}** joined.")
		}
		Events.on(PlayerLeave::class.java) { e ->
			sendServerMessage("Player **${nameToDiscordMessage(e.player.plainName())}** left.")
			sendAdminLogMessage("`${e.player.uuid()}` **${nameToDiscordMessage(e.player.plainName())}** left.")
		}
		Events.on(PlayEvent::class.java) {
			sendServerMessage("__New game started__ on map ${messageToDiscord(Vars.state.map.name())}")
		}
		Events.on(GameOverEvent::class.java) {
			sendServerMessage(formatGameOverMessage(it.winner))
		}

		jda.listener<MessageReceivedEvent> { e ->
			if(e.isWebhookMessage || e.channel.id != channel.id) return@listener
			val member = e.member ?: return@listener
			val msg = e.message
			val [formatted, consoleFormatted] = formatDiscordMessage(msg, member)

			consoleFormatted.forEach(Log::info)
			//go back to main thread
			Core.app.post {
				Call.sendMessage(formatted)
			}
		}
	}

	private fun formatGameOverMessage(winner: Team): String {
		val stats = Vars.state.stats
		val victory = winner == Vars.state.rules.defaultTeam
		val victoryString =
			if(Vars.state.rules.pvp) ": Won by team **${winner.name}**"
			else if(Vars.state.rules.infiniteResources) ""
			else if(winner == Team.derelict && Vars.state.tick / 60 < 180) ": Map skipped"
			else if(Vars.state.rules.attackMode || Vars.state.rules.winWave > 0) ": Player team is ${if(victory) "victorious" else "defeated"}"
			else ""
		return """
		__Game over__ on map ${messageToDiscord(Vars.state.map.name())}$victoryString
		Duration: `${formatDuration((Vars.state.tick / 60).seconds)}`
		Buildings built: `${stats.buildingsBuilt}`
		Units created: `${stats.unitsCreated}`
		Enemies destroyed: `${stats.enemyUnitsDestroyed}`
		Current wave: `${Vars.state.wave}`
		Players online: `${Groups.player.size()}`
		""".trimIndent()
	}

	/**
	 * Formats a discord Message to strings for Mindustry ingame and the Mindustry console.
	 * @return (ingame, console)
	 */
	private suspend fun formatDiscordMessage(
		msg: Message,
		member: Member,
	):Pair<String, List<String>> {
		val authorName = Strings.stripColors(member.effectiveName)
		val authorColor = Color().argb8888(member.colors.primaryRaw)
		val msgContent = msg.contentDisplay.replace("\n", " ")
		var formatted = "[blue]\uE80D [#$authorColor]$authorName: [white]${messageToMindustry(msgContent)}"
		var consoleFormatted = mutableListOf("(Discord) &fi&lc${messageToConsole(authorName)}: &fr&lw${messageToConsole(msgContent)}")
		if(msg.messageReference?.type == MessageReference.MessageReferenceType.DEFAULT){
			//Try to fetch the replied message
			try {
				val repliedTo = msg.messageReference!!.resolve().await()
				val replyContent = repliedTo.contentDisplay.replace("\n", " ")
				val replyName = Strings.stripColors(repliedTo.author.effectiveName)
				//use a '\x1D' to align the '┏' correctly
				formatted = "\u001D[#656565]┏━ [[[#979797]$replyName[]]: [#979797]${messageToMindustry(replyContent)}\n" + formatted
				consoleFormatted.add(0, "\u001D&lk┏━━━&fr ${messageToConsole(repliedTo.author.effectiveName)}: ${messageToConsole(replyContent)}")
			} catch(_: Exception) {
				currentCoroutineContext().ensureActive()
				//they replied to something, write "unknown message"
				formatted = "\u001D[#656565]┏━ replied to unknown message\n" + formatted
				consoleFormatted.add(0, "\u001D&lk┏━━━&fr replied to unknown message")
			}
		}
		if(msg.attachments.any()){
			formatted += "\n[accent]" + msg.attachments.joinToString(" ") {
				"<${
					if(it.isImage) Iconc.fileImage
					else if(it.isVideo) Iconc.fileVideo
					else if(it.contentType?.startsWith("text") ?: false) Iconc.fileText
					else if(it.contentType?.startsWith("audio") ?: false) Iconc.fileAudio
					else if(it.contentType?.contains("zip") ?: false) Iconc.fileArchive
					else Iconc.file
				}>"
			}
			consoleFormatted += " (${msg.attachments.size} attachments)"
		}
		return Pair(formatted, consoleFormatted)
	}

	private fun updateSlashCommands() = jda.updateCommands {
		slash("status", "Shows information about the current game, and all online players.") {
			option<String>("gamemode", "Specify which server you want information on.") {
				addChoice("Attack", "attack")
				addChoice("Survival", "survival")
				addChoice("PVP", "pvp")
				addChoice("Sandbox", "sandbox")
				addChoice("Testing Server", "testsrv")
			}
		}
	}.queue()

	private fun slashCommandHandlers(){
		jda.onCommand("status") { event ->
			val gamemode = event.getOption("gamemode")?.asString
			val shouldHandle = if(gamemode != null){
				Core.settings.getString("mode") == gamemode
			} else {
				if((event.channel as? ICategorizableChannel)?.parentCategory == channel.parentCategory){
					event.channel == channel
				} else {
					//Gamemode is null and the channel is not in the category of linked channels, so
					//none of the instances will respond
					event.hook.setEphemeral(true)
					event.reply("Please specify the gamemode, or run this command in <#${channel.parentCategoryId ?: 0}>").await()
					return@onCommand
				}
			}
			val gamemodeName = when(Core.settings.getString("mode")){
				"attack" -> "Attack"
				"survival" -> "Survival"
				"pvp" -> "PVP"
				"sandbox" -> "Sandbox"
				"testsrv" -> "Testing Server"
				"hexed" -> "Hexed"
				"minigame" -> "Minigame"
				else -> "Unknown"
			}
			if(shouldHandle){
				event.deferReply().queue()
				val color = "\\[#([0-9a-fA-F]{6})]".toRegex().find(Config.serverName.string())?.groupValues[1]?.let(Color::valueOf) ?: Color.white
				event.hook.sendMessageComponents(Container {
					accentColorRaw = color.argb8888()
					text("## $gamemodeName")
					text("Map: ${messageToDiscord(Vars.state.map.name())} by ${messageToDiscord(Vars.state.map.author())}")
					text("Playtime: ${formatDuration((Vars.state.tick / 60).seconds)}")
					text("${Groups.player.size()} player${if(Groups.player.size() == 1) "" else "s"} online")
					mediaGallery {
						Core.app.postAwait {
							try {
								item(FileUpload.fromData(mapScreenshot(), "map.png"))
							} catch(e: Exception){
								Log.err(e)
								item("https://example.com/", "An error occurred while creating the map image.")
							}
						}
					}
					actionRow {
						components += jda.button(label = "Players") { e ->
							e.replyComponents(Container {
								accentColor = java.awt.Color.white
								text("## Players")
								val playersString = Groups.player.joinToString("\n") { nameToDiscordMessage(it.plainName()) }
								if(playersString.any()) text(playersString)
							}).useComponentsV2().await()
						}
					}
				}).useComponentsV2().await()
			}
		}
	}

	private fun formatAdminLogMessage(player: Player, cleanedMessage: String) =
		//Allow sending special chars to discord in the message
		//It won't trigger pings or embeds
		//and it's better to preserve the original sent text
		"`${player.uuid()}` **${nameToDiscordMessage(player.plainName())}**: $cleanedMessage"

	companion object {
		val defaultAllowedMentionsW = AllowedMentions().withParseUsers(true)
		val noAllowedMentionsW = AllowedMentions.none()!!
		val noAllowedMentions = EnumSet.noneOf(MentionType::class.java)!!
	}

	private val messageRate = Ratekeeper()
	private fun shouldLogMessage(player: Player, message:String, cleanedMessage: String): Boolean {
		if(cleanedMessage.startsWith("/ohno")) return false
		// copypasted from Administration.java
		val resetTime = Config.messageRateLimit.num() * 1000L
		if(resetTime > 0 && Time.timeSinceMillis(player.info.lastMessageTime) < resetTime) {
			//suppress message
			return false
		}
		if(message == player.info.lastSentMessage && Time.timeSinceMillis(player.info.lastMessageTime) < 1000 * 10) {
			return false
		}
		return messageRate.allow(15000L, 10) //extra check to avoid getting flooded by DDoSes
	}
	private fun shouldPublishMessage(player: Player, cleanedMessage: String, discordMessage: String): Boolean {
		if(
			cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix()) &&
			//unless it's /t and the mode isn't pvp
			!(cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix() + "t ") && !Vars.state.rules.pvp) &&
			//or unless it's /votekick
			!(cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix() + "votekick "))
		) return false
		var cleanedMessage = cleanedMessage
		//Apply chat filters, but skip the first one (anti spam) since it has side effects.
		Vars.netServer.admins.chatFilters.drop(1).forEach {
			cleanedMessage = it.filter(player, cleanedMessage) ?: return@shouldPublishMessage false
		}
		if(discordMessage.isEmpty()) return false
		//everything is ok
		return true
	}

	private fun sendServerMessage(message: String) {
		ignoreExceptions {
			sendWebhookMessage("Server", serverAvatarUrl.string(), message, noAllowedMentionsW)
		}
	}

	private fun sendWebhookMessage(
		username: String?,
		avatarUrl: String?,
		message: String,
		allowedMentions: AllowedMentions,
	) {
		webhookClient.send(
			WebhookMessageBuilder()
				.setUsername(username)
				.setAvatarUrl(avatarUrl)
				.setContent(message)
				.setAllowedMentions(allowedMentions)
				.also {
					Reflect.set(it, "flags", MessageFlags.SUPPRESS_EMBEDS)
				}
				.build()
		)
	}

	fun sendAdminLogMessage(message: String){
		ignoreExceptions {
			if(adminLogChannel == null) return@ignoreExceptions
			adminLogChannel.sendMessage(
				MessageCreate {
					content = message
					allowedMentionTypes = noAllowedMentions
				}
			).apply {
				isSuppressEmbeds = true
			}.queue()
		}
	}
}
