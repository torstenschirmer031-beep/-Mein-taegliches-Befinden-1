#include "llama.h"
#include <string>
#include <vector>
#include <memory>
#include <stdexcept>
#include <iostream>
#include <iterator>
#include <mutex>
#include <algorithm>
#ifdef __ANDROID__
#include <jni.h>
#endif

static std::mutex guard;
static std::once_flag init;
static std::string infer(const std::string & path, const std::string & prompt, unsigned seed) {
    std::lock_guard<std::mutex> lock(guard);
    std::call_once(init, []{ llama_backend_init(); });
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model(llama_model_load_from_file(path.c_str(),mp), llama_model_free);
    if (!model) throw std::runtime_error("Sprachmodell konnte nicht geladen werden.");
    auto vocab = llama_model_get_vocab(model.get());
    int n = -llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,false,true);
    if(n<=0 || n>1600) throw std::runtime_error("Eingabe zu lang. Bitte weniger Stichpunkte verwenden.");
    std::vector<llama_token> tokens(n);
    if(llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),n,false,true)!=n) throw std::runtime_error("Tokenisierung fehlgeschlagen.");
    auto cp=llama_context_default_params();
    cp.n_ctx=2048; cp.n_batch=512; cp.n_ubatch=256; cp.n_threads=4; cp.n_threads_batch=4;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    if(!ctx) throw std::runtime_error("Nicht genügend Speicher für das Sprachmodell.");
    auto sp=llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.9f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(0.65f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(seed));
    for(int i=0;i<n;i+=512) {
      auto batch=llama_batch_get_one(tokens.data()+i,std::min(512,n-i));
      if(llama_decode(ctx.get(),batch)!=0) throw std::runtime_error("Modellauswertung fehlgeschlagen.");
    }
    std::string out;
    for(int i=0;i<240;i++){
      llama_token t=llama_sampler_sample(sampler.get(),ctx.get(),-1);
      if(llama_vocab_is_eog(vocab,t)) break;
      char buf[256]; int k=llama_token_to_piece(vocab,t,buf,sizeof(buf),0,false);
      if(k<0) throw std::runtime_error("Ausgabefehler.");
      out.append(buf,k);
      if(llama_decode(ctx.get(),llama_batch_get_one(&t,1))!=0) throw std::runtime_error("Textgenerierung fehlgeschlagen.");
    }
    return out;
}
#ifdef __ANDROID__
static std::string fromBytes(JNIEnv *e,jbyteArray a) {
    auto n=e->GetArrayLength(a); std::string s(n,'\0');
    e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(s.data())); return s;
}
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
