package de.befinden.tagebuch;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

final class LocalAi {
    static final String MODEL_URL="https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/dd26da440ef0330c47919d1ecae0966d24022222/qwen2.5-1.5b-instruct-q4_k_m.gguf";
    static final long MODEL_SIZE=1117320736L;
    static native byte[] runModel(byte[] path, byte[] prompt,int seed) throws IOException;
    static native void cancelModel();
    static native void resetCancellation();
    private static volatile boolean loaded;
    private volatile boolean cancelRequested;
    synchronized void cancel(){cancelRequested=true;if(loaded)cancelModel();}
    private final File model;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Context context;
    private volatile boolean busy;
    LocalAi(Context context){ this.context=context.getApplicationContext(); model=new File(context.getFilesDir(),"qwen2.5-1.5b-instruct-q4_k_m.gguf"); }
    boolean ready(){return model.isFile()&&model.length()==MODEL_SIZE;}
    boolean busy(){return busy;}
    private synchronized boolean reserve(){if(busy)return false;busy=true;return true;}
    void importModel(Uri uri,BiConsumer<String,String> done){
        if(!reserve()){done.accept("aiError","Es läuft bereits ein Vorgang.");return;}
        worker.execute(()->{
          File tmp=new File(model.getParentFile(),"model-import.tmp");
          try{
            if(model.getParentFile().getUsableSpace()<MODEL_SIZE+64*1024*1024)throw new IOException("Mindestens 1,2 GB freien Gerätespeicher benötigt.");
            try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){
              if(in==null)throw new IOException("Datei nicht verfügbar.");
              byte[] header=new byte[4];int h=0;while(h<4){int k=in.read(header,h,4-h);if(k<0)break;h+=k;}
              if(h!=4||!java.util.Arrays.equals(header,new byte[]{71,71,85,70}))throw new IOException("Keine gültige GGUF-Datei.");
              out.write(header);long count=4;byte[] buf=new byte[1024*1024];int n;
              while((n=in.read(buf))!=-1){count+=n;if(count>MODEL_SIZE)throw new IOException("Nicht das vorgesehene Modell.");out.write(buf,0,n);}
              if(count!=MODEL_SIZE)throw new IOException("Datei unvollständig oder falsches Modell.");
            }
            if(!tmp.renameTo(model))throw new IOException("Modell konnte nicht gespeichert werden.");
            done.accept("aiReady","Lokales Sprachmodell importiert.");
          }catch(Exception e){tmp.delete();done.accept("aiError",e.getMessage());}finally{busy=false;}
        });
    }
    synchronized void generate(String prompt,int seed,String request,BiConsumer<String,String> done){
        if(!ready()){done.accept("aiError","Bitte zuerst das lokale Sprachmodell importieren.");return;}
        if(!reserve()){done.accept("aiError","Es läuft bereits eine Generierung.");return;}
        cancelRequested=false;
        worker.execute(()->{
          try{
            synchronized(this){if(!loaded){System.loadLibrary("befinden_llm");loaded=true;}resetCancellation();if(cancelRequested)throw new IOException("Generierung abgebrochen.");}
            byte[] result=runModel(model.getAbsolutePath().getBytes(StandardCharsets.UTF_8),prompt.getBytes(StandardCharsets.UTF_8),seed);
            if(result==null)throw new IOException("Keine Modellausgabe.");
            String text=new String(result,StandardCharsets.UTF_8);
            String payload=new org.json.JSONObject().put("request",request).put("text",text).toString();
            busy=false;done.accept("aiResult",payload);
          }catch(Exception|LinkageError e){busy=false;done.accept("aiError","Lokale KI: "+(e.getMessage()==null?"Modell konnte nicht ausgeführt werden.":e.getMessage()));}finally{busy=false;}
        });
    }
}
