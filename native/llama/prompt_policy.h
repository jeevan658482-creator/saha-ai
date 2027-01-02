#pragma once
#include <string>
#include <string_view>
#include <stdexcept>

namespace saha {
// Only the measured Qwen3 ChatML template family uses an explicit no-thinking prefix.
// Other model templates retain their existing formatting.
inline bool qwen3_no_think_supported(std::string_view architecture,std::string_view tmpl){
    return architecture=="qwen3" && tmpl.find("enable_thinking")!=tmpl.npos &&
        tmpl.find("<think>")!=tmpl.npos && tmpl.find("</think>")!=tmpl.npos &&
        tmpl.find("<|im_start|>")!=tmpl.npos;
}
inline bool append_qwen3_no_think(std::string& rendered,size_t maximum){
    constexpr std::string_view suffix="<|im_start|>assistant\n";
    constexpr std::string_view prefix="<think>\n\n</think>\n\n";
    if(rendered.size()<suffix.size() || rendered.compare(rendered.size()-suffix.size(),suffix.size(),suffix)!=0 ||
        rendered.size()>maximum || prefix.size()>maximum-rendered.size())return false;
    rendered.append(prefix);return true;
}
inline std::string_view trim_response(std::string_view v){
    constexpr std::string_view whitespace=" \t\r\n";
    const auto start=v.find_first_not_of(whitespace);
    if(start==v.npos)return {};
    return v.substr(start,v.find_last_not_of(whitespace)-start+1);
}
// A recognized no-thinking model may still emit an unexpected leading thought block.
// Never present an unfinished block or an empty block as the final response.
inline std::string qwen3_final_answer(std::string_view output){
    output=trim_response(output);
    constexpr std::string_view start="<think>",end="</think>";
    if(output.substr(0,start.size())==start){
        auto close=output.find(end,start.size());
        if(close==output.npos)throw std::runtime_error("Local model did not finish a final answer; try a shorter question or a different model");
        output=trim_response(output.substr(close+end.size()));
    }
    if(output.empty()||output.substr(0,start.size())==start||output.substr(0,end.size())==end)
        throw std::runtime_error("Local model returned no usable final answer");
    return std::string(output);
}
}
