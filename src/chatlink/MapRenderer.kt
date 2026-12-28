package chatlink

import arc.*
import arc.graphics.*
import arc.struct.*
import arc.util.*
import dev.minn.jda.ktx.util.*
import mindustry.*
import mindustry.core.*
import mindustry.game.*
import mindustry.game.EventType.*
import mindustry.graphics.*
import mindustry.world.*
import okhttp3.*
import java.io.*


//this is an abomination

class HeadlessTexture : Texture() {
	override fun isDisposed() = false
	override fun draw(pixmap: Pixmap?) {
		//can't draw, we have no graphics
		//do nothing
	}
}


fun blockColorsUrl() =
	mindustryAssetsUrl.string() + "assets/sprites/block_colors.png"

fun ContentLoader.loadColorsHeadless(data: ByteArray){
	val pixmap: Pixmap = Pixmap(data)
	for(i in 0..<pixmap.width) {
		if(blocks().size > i) {
			val color = pixmap.get(i, 0)

			if(color == 0 || color == 255) continue

			val block: Block = block(i)
			block.mapColor.rgba8888(color)
			//partial alpha colors indicate a square sprite
			block.squareSprite = block.mapColor.a > 0.5f
			block.mapColor.a = 1f
			block.hasColor = true
		}
	}
	pixmap.dispose()
	ColorMapper.load()
}

suspend fun loadBlockColors(){
	val http = OkHttpClient()
	val result = http.newCall(Request.Builder().url(blockColorsUrl()).build()).await()
	Vars.content.loadColorsHeadless(result.body.bytes())
}

object HeadlessMinimapRenderer : MinimapRenderer() {
	init {
		//Unregister the events
		val events = Reflect.get<ObjectMap<Any, Seq<Any>>>(Events::class.java, "events")
		events.get(TileChangeEvent::class.java).pop()
		events.get(TilePreChangeEvent::class.java).pop()
		events.get(BuildTeamChangeEvent::class.java).pop()
		reset()
	}

	override fun reset() {
		try {
			super.reset()
		} catch(_: NullPointerException){
			//this will try to create a GL texture and crash because we don't have graphics
			//Need to set the texture field, but it's private
			Reflect.set(MinimapRenderer::class.java, this, "texture", HeadlessTexture())
		}
	}

	/** Must be called on main thread */
	fun render(): Pixmap {
		val hadFog = Vars.state.rules.fog
		try {
			Vars.state.rules.fog = false
			updateAll()
			return pixmap
		} finally {
			Vars.state.rules.fog = hadFog
		}
	}
}

fun mapScreenshot(): InputStream {
	return ByteArrayInputStream(PixmapIO.writePngBytes(HeadlessMinimapRenderer.render()))
}

