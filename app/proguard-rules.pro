# The optional, locally supplied dev-tts AAR is accessed through its public Java API.
-keep class speech.broadcast.SpeechBroadcast { public static *; }
-keep interface speech.broadcast.SpeechBroadcast$Listener { *; }
