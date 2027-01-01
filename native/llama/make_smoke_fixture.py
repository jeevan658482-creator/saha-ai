"""Generate an untrained, deterministic tiny GGUF for JNI smoke tests (not a useful model)."""
import sys
import numpy as np
import gguf

out = sys.argv[1]
dim, ff, heads, layers = 32, 64, 4, 1
tokens = ["<unk>", "<s>", "</s>", "<|im_start|>", "<|im_end|>", "▁", "A"]
tokens += [f"<0x{i:02X}>" for i in range(256)]
types = [2, 3, 3, 3, 3, 1, 1] + [6] * 256
vocab = len(tokens)
writer = gguf.GGUFWriter(out, "llama")
writer.add_name("Saha untrained deterministic smoke fixture")
writer.add_file_type(0)
writer.add_vocab_size(vocab)
writer.add_context_length(1024)
writer.add_embedding_length(dim)
writer.add_block_count(layers)
writer.add_feed_forward_length(ff)
writer.add_head_count(heads)
writer.add_head_count_kv(heads)
writer.add_rope_dimension_count(dim // heads)
writer.add_layer_norm_rms_eps(1e-5)
writer.add_tokenizer_model("llama")
writer.add_tokenizer_pre("default")
writer.add_token_list(tokens)
writer.add_token_types(types)
writer.add_token_scores([0.0] * 7 + [-100.0] * 256)
writer.add_bos_token_id(1)
writer.add_eos_token_id(2)
writer.add_add_bos_token(True)
writer.add_chat_template("{% for message in messages %}{{'<|im_start|>' + message['role'] + '\\n' + message['content'] + '<|im_end|>\\n'}}{% endfor %}{% if add_generation_prompt %}{{ '<|im_start|>assistant\\n' }}{% endif %}")
writer.add_tensor("token_embd.weight", np.ones((vocab, dim), dtype=np.float32))
writer.add_tensor("output_norm.weight", np.ones(dim, dtype=np.float32))
output = np.zeros((vocab, dim), dtype=np.float32)
output[6, :] = 1.0  # Greedy generation always favours printable A.
writer.add_tensor("output.weight", output)
for layer in range(layers):
    prefix = f"blk.{layer}."
    for name in ["attn_norm.weight", "ffn_norm.weight"]:
        writer.add_tensor(prefix + name, np.ones(dim, dtype=np.float32))
    for name in ["attn_q.weight", "attn_k.weight", "attn_v.weight", "attn_output.weight"]:
        writer.add_tensor(prefix + name, np.zeros((dim, dim), dtype=np.float32))
    for name in ["ffn_gate.weight", "ffn_up.weight"]:
        writer.add_tensor(prefix + name, np.zeros((ff, dim), dtype=np.float32))
    writer.add_tensor(prefix + "ffn_down.weight", np.zeros((dim, ff), dtype=np.float32))
writer.write_header_to_file()
writer.write_kv_data_to_file()
writer.write_tensors_to_file()
writer.close()
print(f"Generated synthetic GGUF fixture: {out}")
