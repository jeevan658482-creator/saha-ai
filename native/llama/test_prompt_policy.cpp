#include "prompt_policy.h"
#include <cassert>
#include <iostream>
int main(){
    const std::string tmpl="enable_thinking <|im_start|> <think> </think>";
    assert(saha::qwen3_no_think_supported("qwen3",tmpl));
    assert(!saha::qwen3_no_think_supported("qwen2",tmpl));
    assert(!saha::qwen3_no_think_supported("qwen3","<|im_start|>"));
    std::string p="u<|im_start|>assistant\n";
    const auto old=p;
    assert(saha::append_qwen3_no_think(p,100));
    assert(p==old+"<think>\n\n</think>\n\n");
    std::string small=old;
    assert(!saha::append_qwen3_no_think(small,small.size())&&small==old);
    std::string unknown="other format";
    assert(!saha::append_qwen3_no_think(unknown,100)&&unknown=="other format");
    assert(saha::qwen3_final_answer("  43\n")=="43");
    assert(saha::qwen3_final_answer(" <think>ignored</think>\nFinal")== "Final");
    for(auto v:{"<think>unfinished","<think></think>","   ","<think></think><think>again</think>42","</think>"}){
        bool refused=false;try{saha::qwen3_final_answer(v);}catch(const std::runtime_error&){refused=true;}
        assert(refused);
    }
    std::cout<<"SAHA_PROMPT_POLICY_PASS 14 checks\n";
}
