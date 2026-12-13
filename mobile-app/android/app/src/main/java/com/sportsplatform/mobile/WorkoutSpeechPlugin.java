package com.sportsplatform.mobile;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

@CapacitorPlugin(
    name = "WorkoutSpeech",
    permissions = @Permission(alias = "microphone", strings = Manifest.permission.RECORD_AUDIO)
)
public class WorkoutSpeechPlugin extends Plugin {
    private PluginCall activeCall;
    private SpeechRecognizer recognizer;
    private boolean resumed;
    private boolean requestingPermission;

    @PluginMethod
    public void listen(PluginCall call) {
        getActivity().runOnUiThread(() -> begin(call));
    }

    private void begin(PluginCall call) {
        if (!resumed) {
            call.reject("La aplicación está en segundo plano.", "cancelled");
            return;
        }
        if (activeCall != null || requestingPermission) {
            call.reject("Ya hay un dictado pendiente.", "error");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(getContext())) {
            call.reject("Reconocimiento local no disponible.", "unavailable");
            return;
        }

        activeCall = call;
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            requestingPermission = true;
            requestPermissionForAlias("microphone", call, "microphoneResult");
            return;
        }
        startRecognition();
    }

    @PermissionCallback
    private void microphoneResult(PluginCall call) {
        requestingPermission = false;
        if (call == null || call != activeCall) return;
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            fail("denied");
        } else if (resumed) {
            startRecognition();
        }
    }

    private void startRecognition() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            fail("unavailable");
            return;
        }
        Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        try {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(getContext());
            recognizer.setRecognitionListener(new Listener(activeCall));
            recognizer.startListening(request);
        } catch (SecurityException denied) {
            fail("denied");
        } catch (UnsupportedOperationException unavailable) {
            fail("unavailable");
        }
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            fail("cancelled");
            call.resolve();
        });
    }

    private void fail(String code) {
        if (activeCall == null) return;
        PluginCall call = activeCall;
        release();
        call.reject("No se completó el dictado.", code);
    }

    private void release() {
        activeCall = null;
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
    }

    @Override
    protected void handleOnResume() {
        resumed = true;
        // Android puede entregar el resultado del permiso antes de reanudar la actividad.
        if (activeCall != null && !requestingPermission && recognizer == null) {
            startRecognition();
        }
    }

    @Override
    protected void handleOnPause() {
        resumed = false;
        if (!requestingPermission) fail("cancelled");
    }

    @Override
    protected void handleOnStop() {
        fail("cancelled");
    }

    @Override
    protected void handleOnDestroy() {
        resumed = false;
        fail("cancelled");
    }

    private final class Listener implements RecognitionListener {
        private final PluginCall call;

        Listener(PluginCall call) {
            this.call = call;
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (call == activeCall) notifyListeners("listening", new JSObject());
        }

        @Override
        public void onResults(Bundle results) {
            if (call != activeCall) return;
            var matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (matches == null || matches.isEmpty() || matches.get(0) == null || matches.get(0).trim().isEmpty()) {
                fail("no-speech");
                return;
            }
            JSObject response = new JSObject();
            response.put("text", matches.get(0).trim());
            release();
            call.resolve(response);
        }

        @Override
        public void onError(int error) {
            if (call != activeCall) return;
            fail(switch (error) {
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "denied";
                case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech";
                case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "unavailable";
                default -> "error";
            });
        }

        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsDb) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onPartialResults(Bundle partialResults) {}
        @Override public void onEvent(int eventType, Bundle params) {}
    }
}
