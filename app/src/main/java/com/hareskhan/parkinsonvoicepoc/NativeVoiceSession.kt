package com.hareskhan.parkinsonvoicepoc

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import org.json.JSONObject
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/**
 * Audio-only native WebRTC. Every peer operation and teardown runs on one worker;
 * WebView is used for displaying text only and never owns microphone capture.
 */
class NativeVoiceSession(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onLine: (String) -> Unit
) {
    private val worker = Executors.newSingleThreadExecutor()
    private var factory: PeerConnectionFactory? = null
    private var audioModule: JavaAudioDeviceModule? = null
    private var peer: PeerConnection? = null
    private var source: AudioSource? = null
    private var track: AudioTrack? = null
    private var channel: DataChannel? = null
    @Volatile private var generation = 0
    @Volatile private var disposed = false
    private var audioManager: AudioManager? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var previousSpeaker = false
    private var greeted = false

    private fun queue(task: () -> Unit) {
        if (!disposed) {
            try { worker.execute { if (!disposed) task() } }
            catch (_: java.util.concurrent.RejectedExecutionException) {}
        }
    }

    fun start(secret: String) {
        val attempt = ++generation
        queue {
            closeAudio()
            try {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context)
                        .setEnableInternalTracer(false).createInitializationOptions()
                )
                audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audioManager?.let {
                    previousMode = it.mode
                    previousSpeaker = it.isSpeakerphoneOn
                    it.mode = AudioManager.MODE_IN_COMMUNICATION
                    it.isSpeakerphoneOn = true
                }
                val module = JavaAudioDeviceModule.builder(context)
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                        override fun onWebRtcAudioRecordInitError(message: String) =
                            fail(attempt, "Native microphone initialization failed: " + message)
                        override fun onWebRtcAudioRecordStartError(
                            code: JavaAudioDeviceModule.AudioRecordStartErrorCode, message: String
                        ) = fail(attempt, "Native microphone could not start: " + message)
                        override fun onWebRtcAudioRecordError(message: String) =
                            fail(attempt, "Native microphone error: " + message)
                    })
                    .createAudioDeviceModule()
                audioModule = module
                factory = PeerConnectionFactory.builder().setAudioDeviceModule(module)
                    .createPeerConnectionFactory()
                val config = PeerConnection.RTCConfiguration(emptyList<PeerConnection.IceServer>()).apply {
                    sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                }
                val connection = factory!!.createPeerConnection(config, object : PeerConnection.Observer {
                    override fun onSignalingChange(state: PeerConnection.SignalingState) {}
                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                        if (state == PeerConnection.IceConnectionState.FAILED)
                            fail(attempt, "Voice network connection failed. Tap Start to retry.")
                    }
                    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
                    override fun onIceCandidate(candidate: IceCandidate) {}
                    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
                    override fun onAddStream(stream: MediaStream) {}
                    override fun onRemoveStream(stream: MediaStream) {}
                    override fun onDataChannel(dataChannel: DataChannel) {}
                    override fun onRenegotiationNeeded() {}
                    override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                        queue {
                            if (attempt == generation) (receiver.track() as? AudioTrack)?.setEnabled(true)
                        }
                    }
                }) ?: throw IllegalStateException("Could not create native voice connection")
                peer = connection
                source = factory!!.createAudioSource(MediaConstraints().apply {
                    optional.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    optional.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                })
                track = factory!!.createAudioTrack("native-microphone", source!!).apply { setEnabled(true) }
                connection.addTrack(track!!, listOf("voice"))
                val events = connection.createDataChannel("oai-events", DataChannel.Init())
                channel = events
                greeted = false
                events.registerObserver(object : DataChannel.Observer {
                    override fun onBufferedAmountChange(previousAmount: Long) {}
                    override fun onStateChange() {
                        queue {
                            if (attempt == generation && events.state() == DataChannel.State.OPEN && !greeted) {
                                greeted = true
                                onStatus("Connected • speak naturally")
                                val greeting = JSONObject().put("type", "response.create").put("response",
                                    JSONObject().put("instructions",
                                        "For your opening turn, say only: Hello! I'm your AI assistant. What's your name? Then wait for their answer. This is a test using fictional medication information. Ask one question at a time and do not recommend medication changes."))
                                events.send(DataChannel.Buffer(
                                    ByteBuffer.wrap(greeting.toString().toByteArray(Charsets.UTF_8)), false))
                            }
                        }
                    }
                    override fun onMessage(buffer: DataChannel.Buffer) {
                        if (buffer.binary) return
                        val bytes = ByteArray(buffer.data.remaining())
                        buffer.data.get(bytes)
                        queue { if (attempt == generation) handleEvent(String(bytes, Charsets.UTF_8)) }
                    }
                })
                onStatus("Opening native Android microphone…")
                connection.createOffer(object : SdpObserverAdapter() {
                    override fun onCreateSuccess(description: SessionDescription) {
                        queue {
                            if (attempt != generation) return@queue
                            connection.setLocalDescription(object : SdpObserverAdapter() {
                                override fun onSetSuccess() {
                                    queue {
                                        if (attempt == generation)
                                            exchangeSdp(attempt, connection, description.description, secret)
                                    }
                                }
                                override fun onSetFailure(error: String) =
                                    fail(attempt, "Native audio setup failed: " + error)
                            }, description)
                        }
                    }
                    override fun onCreateFailure(error: String) =
                        fail(attempt, "Native audio offer failed: " + error)
                }, MediaConstraints())
            } catch (e: Exception) {
                fail(attempt, "Native voice setup failed: " + (e.message ?: e.javaClass.simpleName))
            } catch (_: LinkageError) {
                fail(attempt, "Native audio library could not load on this device.")
            }
        }
    }

    private fun exchangeSdp(attempt: Int, connection: PeerConnection, offer: String, secret: String) {
        var request: HttpURLConnection? = null
        try {
            onStatus("Connecting native audio to AI…")
            request = URL("https://api.openai.com/v1/realtime/calls").openConnection() as HttpURLConnection
            request.requestMethod = "POST"
            request.connectTimeout = 15000
            request.readTimeout = 20000
            request.setRequestProperty("Authorization", "Bearer " + secret)
            request.setRequestProperty("Content-Type", "application/sdp")
            request.doOutput = true
            request.outputStream.use { it.write(offer.toByteArray(Charsets.UTF_8)) }
            val code = request.responseCode
            if (code !in 200..299) throw IllegalStateException("Voice connection returned HTTP " + code)
            val answer = request.inputStream.bufferedReader().use { it.readText() }
            if (attempt != generation) return
            connection.setRemoteDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {}
                override fun onSetFailure(error: String) =
                    fail(attempt, "AI audio answer failed: " + error)
            }, SessionDescription(SessionDescription.Type.ANSWER, answer))
        } catch (e: Exception) {
            fail(attempt, e.message ?: "Voice connection failed")
        } finally { request?.disconnect() }
    }

    private fun handleEvent(text: String) {
        try {
            val event = JSONObject(text)
            when (event.optString("type")) {
                "conversation.item.input_audio_transcription.completed" ->
                    onLine("You: " + event.optString("transcript"))
                "response.audio_transcript.done", "response.output_audio_transcript.done" ->
                    onLine("Assistant: " + event.optString("transcript"))
                "input_audio_buffer.speech_started" -> onStatus("Listening…")
                "input_audio_buffer.speech_stopped" -> onStatus("Responding…")
                "response.done" -> {
                    val response = event.optJSONObject("response")
                    if (response?.optString("status") == "failed") {
                        onLine("AI response failed. Please try again.")
                    }
                    onStatus("Connected • speak naturally")
                }
                "error" -> {
                    val error = event.optJSONObject("error")
                    onLine("AI error: " + error?.optString("code", "unknown"))
                }
            }
        } catch (_: Exception) { onLine("Received an unreadable voice event.") }
    }

    private fun fail(attempt: Int, message: String) {
        queue {
            if (attempt == generation) {
                onStatus(message)
                closeAudio()
            }
        }
    }

    fun stop() {
        ++generation
        queue { closeAudio() }
    }

    private fun closeAudio() {
        greeted = false
        channel?.unregisterObserver()
        channel?.close()
        channel?.dispose()
        channel = null
        peer?.close()
        peer?.dispose()
        peer = null
        track?.dispose()
        track = null
        source?.dispose()
        source = null
        factory?.dispose()
        factory = null
        audioModule?.release()
        audioModule = null
        audioManager?.let {
            it.isSpeakerphoneOn = previousSpeaker
            it.mode = previousMode
        }
        audioManager = null
    }

    fun dispose() {
        if (disposed) return
        ++generation
        disposed = true
        worker.execute { closeAudio() }
        worker.shutdown()
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String) {}
        override fun onSetFailure(error: String) {}
    }
}
