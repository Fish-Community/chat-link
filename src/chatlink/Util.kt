package chatlink

import arc.Application
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.time.Duration

fun <R>ignoreExceptions(fn: () -> R){
	try {
		val _ = fn()
	} catch(e: Exception){
		// println(e)
	}
}

fun formatDuration(duration: Duration) =
	duration.toComponents { h, m, s, _ ->
		"${h}h ${m}m ${s}s"
	}

suspend fun <R> Application.postAwait(r: () -> R) = suspendCancellableCoroutine { continuation ->
	post {
		continuation.resume(r(), null)
	}
}
