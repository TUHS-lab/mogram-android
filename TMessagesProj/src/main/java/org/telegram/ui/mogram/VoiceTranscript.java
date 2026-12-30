// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.content.Intent;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import java.io.*;
import java.nio.*;
import java.util.ArrayList;

@android.annotation.TargetApi(33)
public final class VoiceTranscript implements RecognitionListener {
    private final ChatActivity owner;
    private SpeechRecognizer recognizer;
    private ParcelFileDescriptor reader;
    private volatile boolean closed;
    private final Runnable timeout = () -> finish(null);
    private AlertDialog progress;

    public VoiceTranscript(ChatActivity owner) { this.owner = owner; }

    public void start(File file) {
        if (owner.getParentActivity()==null) return;
        try {
            if (!file.isFile() || file.length()>8*1024*1024 ||
                    !SpeechRecognizer.isOnDeviceRecognitionAvailable(owner.getParentActivity())) {
                finish(null);
                return;
            }
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(owner.getParentActivity());
            recognizer.setRecognitionListener(this);
            ParcelFileDescriptor[] ends = ParcelFileDescriptor.createPipe();
            reader = ends[0];
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE,reader);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT,1);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,16000);
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            Thread decoder = new Thread(() -> {
                try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(ends[1])) {
                    decode(file,out);
                } catch (Exception failed) { AndroidUtilities.runOnUIThread(timeout); }
            },"MogVoice");
            decoder.start();
            progress = new AlertDialog.Builder(owner.getParentActivity())
                    .setTitle(LocaleController.getString(R.string.MogTranscript))
                    .setMessage(LocaleController.getString(R.string.MogListening))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel),(d,i)->close()).create();
            progress.setOnCancelListener(d->close());
            owner.showDialog(progress);
            AndroidUtilities.runOnUIThread(timeout,75000);
            recognizer.startListening(intent);
        } catch (Exception unavailable) { finish(null); }
    }

    private void decode(File file, OutputStream output) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            MediaFormat fmt = extractor.getTrackFormat(0);
            String mime=fmt.getString(MediaFormat.KEY_MIME);
            if (!"audio/opus".equals(mime) && !"audio/mp4a-latm".equals(mime)) throw new IOException();
            extractor.selectTrack(0);
            codec=MediaCodec.createDecoderByType(mime);
            codec.configure(fmt,null,null,0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean eos=false;
            int sent=0,phase=0;
            byte[] chunk=new byte[4096];
            while (!closed) {
                int i=eos ? -1 : codec.dequeueInputBuffer(10000);
                if (i>=0) {
                    int n=extractor.readSampleData(codec.getInputBuffer(i),0);
                    eos=n<0;
                    codec.queueInputBuffer(i,0,Math.max(0,n),Math.max(0,extractor.getSampleTime()),
                            eos ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!eos) extractor.advance();
                }
                int k=codec.dequeueOutputBuffer(info,10000);
                if (k<0) continue;
                MediaFormat decoded=codec.getOutputFormat(k);
                int rate=decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                int channels=decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if (rate<16000 || channels<1 || channels>2 ||
                        decoded.getInteger(MediaFormat.KEY_PCM_ENCODING,2)!=2) throw new IOException();
                ByteBuffer pcm=codec.getOutputBuffer(k).order(ByteOrder.LITTLE_ENDIAN);
                int used=0;
                for (int p=info.offset; p+channels*2<=info.offset+info.size; p+=channels*2) {
                    phase+=16000;
                    if (phase<rate) continue;
                    phase-=rate;
                    int value=pcm.getShort(p);
                    if (channels==2) value=(value+pcm.getShort(p+2))/2;
                    if (++sent>16000*61) throw new IOException();
                    chunk[used++]=(byte)value;
                    chunk[used++]=(byte)(value>>8);
                    if (used==chunk.length) { output.write(chunk); used=0; }
                }
                if (used>0) output.write(chunk,0,used);
                codec.releaseOutputBuffer(k,false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0) break;
            }
        } finally {
            if (codec!=null) codec.release();
            extractor.release();
        }
    }

    public void close() {
        if (closed) return;
        closed=true;
        AndroidUtilities.cancelRunOnUIThread(timeout);
        if (recognizer!=null) recognizer.destroy();
        if (reader!=null) try { reader.close(); } catch(IOException ignored) {}
        if (progress!=null) progress.dismiss();
    }
    private void finish(String text) {
        if (closed) return;
        close();
        if (owner.isFinished || owner.getParentActivity()==null) return;
        if (text==null || text.isEmpty()) {
            Toast.makeText(owner.getParentActivity(),LocaleController.getString(R.string.MogSpeechFailed),Toast.LENGTH_LONG).show();
        } else {
            owner.showDialog(new AlertDialog.Builder(owner.getParentActivity())
                    .setTitle(LocaleController.getString(R.string.MogTranscript)).setMessage(text)
                    .setPositiveButton(LocaleController.getString(R.string.OK),null).create());
        }
    }
    @Override public void onResults(Bundle b) {
        ArrayList<String> lines=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        finish(lines==null || lines.isEmpty() ? null : lines.get(0));
    }
    @Override public void onError(int error) { finish(null); }
    @Override public void onReadyForSpeech(Bundle p) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onRmsChanged(float v) {}
    @Override public void onBufferReceived(byte[] data) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onPartialResults(Bundle b) {}
    @Override public void onEvent(int i, Bundle b) {}
}
