#include "llama.h"
#include <string>
#include <vector>
#include <memory>
#include <stdexcept>
#include <iostream>
#include <iterator>
#include <mutex>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <thread>
#ifdef __ANDROID__
#include <jni.h>
#endif

static std::mutex guard;
static std::once_flag init;
static std::atomic<bool> cancelled{false};
using Clock=std::chrono::steady_clock;
struct Deadline { Clock::time_point end; };
static bool stop(void *p){return cancelled.load()||Clock::now()>=static_cast<Deadline*>(p)->end;}
static bool loadProgress(float,void *p){return !stop(p);}
static void check(Deadline &d){if(stop(&d))throw std::runtime_error("Zeitlimit erreicht oder Generierung abgebrochen.");}
static std::string infer(const std::string & path, const std::string & prompt, unsigned seed) {
    std::lock_guard<std::mutex> lock(guard);
    std::call_once(init, []{ llama_backend_init(); });
    Deadline d{Clock::now()+std::chrono::seconds(60)};
    check(d);
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0; mp.use_mmap=true;
    mp.progress_callback=loadProgress; mp.progress_callback_user_data=&d;
    // Keep the loaded model while the process remains alive; reuse for subsequent notes.
    static std::unique_ptr<llama_model, decltype(&llama_model_free)> model(nullptr,llama_model_free);
    static std::string loadedPath;
    if(!model || loadedPath!=path){model.reset();model.reset(llama_model_load_from_file(path.c_str(),mp));loadedPath=path;}
    check(d);
    if (!model) throw std::runtime_error("Sprachmodell konnte nicht geladen werden.");
    auto vocab = llama_model_get_vocab(model.get());
    int n = -llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,false,true);
    if(n<=0 || n>1600) throw std::runtime_error("Eingabe zu lang. Bitte weniger Stichpunkte verwenden.");
    std::vector<llama_token> tokens(n);
    if(llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),n,false,true)!=n) throw std::runtime_error("Tokenisierung fehlgeschlagen.");
    auto cp=llama_context_default_params();
    cp.n_ctx=2048; cp.n_batch=256; cp.n_ubatch=128;
    unsigned cores=std::thread::hardware_concurrency();
    cp.n_threads=static_cast<int>(std::max(2u,std::min(4u,cores))); cp.n_threads_batch=cp.n_threads;
    cp.abort_callback=stop; cp.abort_callback_data=&d;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    if(!ctx) throw std::runtime_error("Nicht genügend Speicher für das Sprachmodell.");
    auto sp=llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.9f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(0.65f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(seed));
    for(int i=0;i<n;i+=256) {
      check(d);
      auto batch=llama_batch_get_one(tokens.data()+i,std::min(256,n-i));
      if(llama_decode(ctx.get(),batch)!=0) throw std::runtime_error("Modellauswertung fehlgeschlagen.");
    }
    std::string out;
    for(int i=0;i<165;i++){
      check(d);
      llama_token t=llama_sampler_sample(sampler.get(),ctx.get(),-1);
      if(llama_vocab_is_eog(vocab,t)) break;
      char buf[256]; int k=llama_token_to_piece(vocab,t,buf,sizeof(buf),0,false);
      if(k<0) throw std::runtime_error("Ausgabefehler.");
      out.append(buf,k);
      if(llama_decode(ctx.get(),llama_batch_get_one(&t,1))!=0) throw std::runtime_error("Textgenerierung fehlgeschlagen.");
    }
    check(d);
    return out;
}
#ifdef __ANDROID__
static std::string fromBytes(JNIEnv *e,jbyteArray a) {
    auto n=e->GetArrayLength(a); std::string s(n,'\0');
    e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(s.data())); return s;
}
extern "C" JNIEXPORT void JNICALL Java_de_befinden_tagebuch_LocalAi_resetCancellation(JNIEnv*,jclass){cancelled.store(false);}
extern "C" JNIEXPORT void JNICALL Java_de_befinden_tagebuch_LocalAi_cancelModel(JNIEnv*,jclass){cancelled.store(true);}
extern "C" JNIEXPORT jbyteArray JNICALL Java_de_befinden_tagebuch_LocalAi_runModel(JNIEnv *e,jclass,jbyteArray path,jbyteArray prompt,jint seed){
    try{
       auto out=infer(fromBytes(e,path),fromBytes(e,prompt),static_cast<unsigned>(seed));
       auto result=e->NewByteArray(out.size());
       if(result)e->SetByteArrayRegion(result,0,out.size(),reinterpret_cast<const jbyte*>(out.data()));
       return result;
    } catch(const std::exception &ex){ auto cls=e->FindClass("java/io/IOException"); if(cls)e->ThrowNew(cls,ex.what()); return nullptr; }
}
#else
int main(int argc,char **argv){
  if(argc!=3) return 2;
  try { std::string input((std::istreambuf_iterator<char>(std::cin)),{}); std::cout<<infer(argv[1],input,std::stoul(argv[2])); return 0; }
  catch(const std::exception &e){std::cerr<<e.what();return 1;}
}
#endif
