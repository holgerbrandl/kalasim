package org.kalasim.examples.parcelsorting

import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.io.File
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val USAGE = """
Simulates parcel sorting and palletizing, and shows its animation in the browser.

  --minutes <n>    Simulated time in minutes (default 60)
  --seed <n>       Random seed (default 42)
  --iat <seconds>  Mean time between arrivals per infeed (default 17)
  --no-breakdowns  Disable machine failures
  --out <file>     Recording to be written (default build/recordings/parcel-sorting.jsonl)
  --port <n>       Preferred port of the viewer (default 8090)
  --no-browser     Start the viewer without opening the browser
  --no-viewer      Write the recording only
"""

fun main(args: Array<String>) {
    val options = parseOptions(args)

    val config = PlantConfig(
        randomSeed = options["--seed"]?.toInt() ?: 42,
        meanInterArrival = (options["--iat"]?.toDouble() ?: 17.0).seconds,
        breakdowns = "--no-breakdowns" !in options
    )
    val duration = (options["--minutes"]?.toDouble() ?: 60.0).minutes
    val recording = File(options["--out"] ?: "build/recordings/parcel-sorting.jsonl")

    val recorder = Recorder()
    val plant = createPlant(config, recorder)
    val wallTime = measureTime { plant.env.run(duration) }
    recorder.write(recording, plant)

    println("Simulated $duration in $wallTime: ${plant.kpis}")
    println("Recording: ${recording.absolutePath}")

    if("--no-viewer" in options) return

    val url = serveViewer(recording, options["--port"]?.toInt() ?: 8090)
    println("Viewer:    $url (press Ctrl+C to stop)")

    if("--no-browser" !in options) openBrowser(url)
}

private fun parseOptions(args: Array<String>): Map<String, String> {
    val flags = setOf("--no-breakdowns", "--no-browser", "--no-viewer")
    val settings = setOf("--minutes", "--seed", "--iat", "--out", "--port")

    return buildMap {
        val remaining = ArrayDeque(args.asList())
        while(remaining.isNotEmpty()) {
            when(val option = remaining.removeFirst()) {
                in flags -> put(option, "")
                in settings if remaining.isNotEmpty() -> put(option, remaining.removeFirst())
                else -> {
                    println(USAGE.trim())
                    exitProcess(if(option == "--help") 0 else 1)
                }
            }
        }
    }
}

private val contentTypes = mapOf(
    "html" to "text/html; charset=utf-8",
    "js" to "text/javascript; charset=utf-8",
    "css" to "text/css; charset=utf-8"
)

/** Serve the viewer and the [recording] on the local machine only. Returns the URL of the viewer. */
private fun serveViewer(recording: File, preferredPort: Int): String {
    val server = createServer(preferredPort)

    server.createContext("/") { exchange ->
        exchange.use {
            val path = exchange.requestURI.path.removePrefix("/").ifEmpty { "index.html" }
            val (content, type) = when {
                path == "recording.jsonl" -> recording.readBytes() to "application/x-ndjson"
                ".." in path -> null to null
                else -> Recorder::class.java.getResourceAsStream("/viewer/$path")?.use { it.readBytes() } to
                        contentTypes[path.substringAfterLast('.')]
            }

            if(content == null || type == null) {
                exchange.sendResponseHeaders(404, -1)
            } else {
                exchange.responseHeaders.add("Content-Type", type)
                exchange.responseHeaders.add("Cache-Control", "no-store")
                exchange.sendResponseHeaders(200, content.size.toLong())
                exchange.responseBody.write(content)
            }
        }
    }
    server.start()

    return "http://localhost:${server.address.port}/"
}

/** Use another free port if [preferredPort] is taken, e.g. by a previous run. */
private fun createServer(preferredPort: Int): HttpServer {
    val host = InetAddress.getLoopbackAddress()
    return try {
        HttpServer.create(InetSocketAddress(host, preferredPort), 0)
    } catch(_: BindException) {
        HttpServer.create(InetSocketAddress(host, 0), 0)
    }
}

private fun openBrowser(url: String) {
    val isOpened = runCatching {
        Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE) &&
                true.also { Desktop.getDesktop().browse(URI(url)) }
    }.getOrDefault(false)

    if(!isOpened) println("Could not open the browser. Please open $url manually.")
}
