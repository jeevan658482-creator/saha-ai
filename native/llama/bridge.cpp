// Saha AI trial adapter. Upstream llama.cpp is MIT; see THIRD_PARTY_LICENSE.
#include <jni.h>
#include "llama.h"
#include "prompt_policy.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
using Clock = std::chrono::steady_clock;
struct Budget { Clock::time_point end; };
std::mutex inference_lock;
std::once_flag initialized;
std::atomic<bool> cancelled{false};
bool abort_requested(void* user) {
    return cancelled.load() || Clock::now() > static_cast<Budget*>(user)->end;
}
bool loading(float, void* user) { return !abort_requested(user); }
std::string bytes(JNIEnv* env, jbyteArray value) {
    if (!value) throw std::runtime_error("Missing trial input");
    const auto length=env->GetArrayLength(value);
    if (length > 16384) throw std::runtime_error("Trial input too long");
    std::string result(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(value,0,length,reinterpret_cast<jbyte*>(result.data()));
    if(result.find('\0')!=std::string::npos)throw std::runtime_error("Invalid trial input");
    return result;
}
std::string infer(const std::string& path,const std::string& prompt) {
    std::unique_lock<std::mutex> guard(inference_lock,std::try_to_lock);
    if(!guard.owns_lock())throw std::runtime_error("Another local trial is running");
    if(prompt.empty()||prompt.size()>8192)throw std::runtime_error("Invalid prompt size");
    cancelled.store(false);
    Budget budget{Clock::now()+std::chrono::seconds(60)};
    std::call_once(initialized,[]{llama_backend_init();});
    auto mp=llama_model_default_params();
    mp.n_gpu_layers=0;mp.progress_callback=loading;mp.progress_callback_user_data=&budget;
    std::unique_ptr<llama_model,decltype(&llama_model_free)> model(llama_model_load_from_file(path.c_str(),mp),llama_model_free);
    if(!model)throw std::runtime_error("Could not load or finish loading GGUF model");
    auto cp=llama_context_default_params();cp.n_ctx=1024;cp.n_batch=1024;cp.n_ubatch=256;
    cp.n_threads=4;cp.n_threads_batch=4;cp.abort_callback=abort_requested;cp.abort_callback_data=&budget;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    if(!ctx)throw std::runtime_error("Could not allocate local context");
    auto* vocab=llama_model_get_vocab(model.get());
    auto* tmpl=llama_model_chat_template(model.get(),nullptr);
    if(!vocab||!tmpl)throw std::runtime_error("Model has no supported chat template");
    char architecture[64]{};
    const int archlen=llama_model_meta_val_str(model.get(),"general.architecture",architecture,sizeof(architecture));
    const bool qwen3=archlen>0&&archlen<static_cast<int>(sizeof(architecture))&&
        saha::qwen3_no_think_supported(std::string_view(architecture,archlen),tmpl);
    const char* policy="You are a helpful assistant. Give accurate, concise English answers. Follow the requested answer format exactly. If the answer is unknown, state that. Do not claim actions were performed unless confirmed.";
    llama_chat_message msgs[2]={{"system",policy},{"user",prompt.c_str()}};
    std::vector<char> formatted(16384);
    int n=llama_chat_apply_template(tmpl,qwen3?msgs:msgs+1,qwen3?2:1,true,formatted.data(),formatted.size());
    if(n<=0||n>static_cast<int>(formatted.size()))throw std::runtime_error("Unsupported or oversized chat template");
    if(qwen3){
        std::string rendered(formatted.data(),n);
        if(!saha::append_qwen3_no_think(rendered,formatted.size()))throw std::runtime_error("Unsupported or oversized Qwen3 chat template");
        std::copy(rendered.begin(),rendered.end(),formatted.begin());n=static_cast<int>(rendered.size());
    }
    std::vector<llama_token> tokens(1024);
    int count=llama_tokenize(vocab,formatted.data(),n,tokens.data(),tokens.size(),true,true);
    if(count<=0||count>900)throw std::runtime_error("Prompt exceeds local trial context");
    if(llama_decode(ctx.get(),llama_batch_get_one(tokens.data(),count))!=0)throw std::runtime_error("Local prompt decode failed");
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_init_greedy(),llama_sampler_free);
    if(!sampler)throw std::runtime_error("Local sampler unavailable");
    std::string output;
    const int limit=std::min(96,1024-count);
    for(int i=0;i<limit;i++){
        if(abort_requested(&budget))throw std::runtime_error("Local trial cancelled or timed out");
        llama_token token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if(llama_vocab_is_eog(vocab,token))break;
        std::vector<char> piece(256);
        int written=llama_token_to_piece(vocab,token,piece.data(),piece.size(),0,false);
        if(written<0 && written>=-4096){piece.resize(-written);written=llama_token_to_piece(vocab,token,piece.data(),piece.size(),0,false);}
        if(written<0||written>static_cast<int>(piece.size()))throw std::runtime_error("Local token decode failed");
        output.append(piece.data(),written);
        if(i+1<limit && llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0)throw std::runtime_error("Local generation interrupted");
    }
    if(qwen3)output=saha::qwen3_final_answer(output);
    if(output.empty())throw std::runtime_error("Local trial returned no text");
    return output;
}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_saha_ai_LlamaTrialNative_inferNative(JNIEnv* env,jclass,jbyteArray path,jbyteArray prompt){
    try{
        auto result=infer(bytes(env,path),bytes(env,prompt));
        auto data=env->NewByteArray(static_cast<jsize>(result.size()));
        if(data)env->SetByteArrayRegion(data,0,static_cast<jsize>(result.size()),reinterpret_cast<const jbyte*>(result.data()));
        return data;
    }catch(const std::exception& ex){
        auto err=env->FindClass("java/lang/IllegalStateException");
        if(err)env->ThrowNew(err,ex.what());
        return nullptr;
    }
}
extern "C" JNIEXPORT void JNICALL Java_org_saha_ai_LlamaTrialNative_cancelNative(JNIEnv*,jclass){cancelled.store(true);}
