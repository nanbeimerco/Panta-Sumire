// libzenz.so: zenz (a GPT-2 kana-kanji model) for Mozkey on Android, in process.
//
// On the desktop Mozkey runs llama-server and asks it for a greedy completion of
// the zenz prompt. Android cannot run that helper process, so this library wraps
// llama.cpp behind a small C API that the engine loads with dlopen:
//
//   zenz_open(model_path, n_threads)   -> 0 on success
//   zenz_generate(prompt, ...)         -> greedy completion, like llama-server's
//                                         /completion with temperature 0, top_k 1
//   zenz_close()
//
// The prompt's tokens that match the previous prompt keep their KV cache (the
// same as llama-server's cache_prompt), so typing one more character costs the
// new tokens only. Calls are serialized by the caller (one worker thread).
#include <atomic>
#include <chrono>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

namespace {

std::mutex g_mutex;
llama_model* g_model = nullptr;
llama_context* g_ctx = nullptr;
const llama_vocab* g_vocab = nullptr;
std::vector<llama_token> g_cached;  // tokens whose KV entries are in the cache

void QuietLog(ggml_log_level, const char*, void*) {}

bool Decode(const llama_token* tokens, int n) {
  // llama_batch_get_one takes a non-const pointer but does not modify it.
  llama_batch batch = llama_batch_get_one(const_cast<llama_token*>(tokens), n);
  return llama_decode(g_ctx, batch) == 0;
}

// Finds the earliest stop marker in the accumulated UTF-8 text:
// newline, CR, U+EE00..U+EE0F (EE B8 80..8F, which Zenz's tokenizer emits as
// three 1-byte tokens), or special text markers.
size_t FindStopMarker(const std::string& text) {
  size_t stop = std::string::npos;
  for (size_t i = 0; i < text.size(); ++i) {
    const unsigned char c = static_cast<unsigned char>(text[i]);
    if (c == '\n' || c == '\r') {
      stop = i;
      break;
    }
    if (i + 2 < text.size() && c == 0xEE &&
        static_cast<unsigned char>(text[i + 1]) == 0xB8 &&
        (static_cast<unsigned char>(text[i + 2]) & 0xF0) == 0x80) {
      stop = i;
      break;
    }
  }
  static constexpr const char* kSpecialMarkers[] = {
      "<s>", "</s>", "<unk>", "<|endoftext|>"};
  for (const char* marker : kSpecialMarkers) {
    const size_t pos = text.find(marker);
    if (pos != std::string::npos && (stop == std::string::npos || pos < stop)) {
      stop = pos;
    }
  }
  return stop;
}

// Strips any incomplete trailing UTF-8 byte sequence (e.g., if generation hit
// max_tokens or EOG mid-sequence).
void TrimTrailingIncompleteUtf8(std::string* text) {
  while (!text->empty()) {
    size_t i = text->size();
    while (i > 0 && (static_cast<unsigned char>((*text)[i - 1]) & 0xC0) == 0x80) --i;
    if (i == 0) {
      text->clear();
      return;
    }
    const unsigned char lead = static_cast<unsigned char>((*text)[i - 1]);
    size_t need = 1;
    if (lead < 0x80) need = 1;
    else if ((lead & 0xE0) == 0xC0) need = 2;
    else if ((lead & 0xF0) == 0xE0) need = 3;
    else if ((lead & 0xF8) == 0xF0) need = 4;
    else { text->resize(i - 1); continue; }
    if (text->size() - (i - 1) < need) {
      text->resize(i - 1);
      continue;
    }
    break;
  }
}

}  // namespace

extern "C" {

__attribute__((visibility("default"))) int zenz_open(const char* model_path, int n_threads) {
  std::lock_guard<std::mutex> lock(g_mutex);
  if (g_ctx != nullptr) return 0;
  llama_log_set(QuietLog, nullptr);
  llama_backend_init();
  llama_model_params mp = llama_model_default_params();
  g_model = llama_model_load_from_file(model_path, mp);
  if (g_model == nullptr) return -1;
  llama_context_params cp = llama_context_default_params();
  cp.n_ctx = 512;
  cp.n_batch = 256;
  cp.n_ubatch = 256;
  cp.n_threads = n_threads;
  cp.n_threads_batch = n_threads;
  cp.no_perf = true;
  g_ctx = llama_init_from_model(g_model, cp);
  if (g_ctx == nullptr) {
    llama_model_free(g_model);
    g_model = nullptr;
    return -2;
  }
  g_vocab = llama_model_get_vocab(g_model);
  g_cached.clear();
  return 0;
}

// Greedy completion of [prompt], at most [max_tokens] tokens, stopping at an
// end-of-generation token, a newline or a zenz control character (U+EE00..EE0F).
// Writes UTF-8 (NUL-terminated) to [out]. Returns its length, or < 0:
//   -1 not open, -2 prompt too long, -3 decode failed, -4 cancelled, -5 timeout.
__attribute__((visibility("default"))) int zenz_generate(const char* prompt, int max_tokens,
                                                         int timeout_ms, const std::atomic<int>* cancel,
                                                         char* out, int out_cap) {
  std::lock_guard<std::mutex> lock(g_mutex);
  if (out_cap > 0) out[0] = '\0';
  if (g_ctx == nullptr) return -1;
  const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeout_ms);
  const int n_ctx = static_cast<int>(llama_n_ctx(g_ctx));
  const int len = static_cast<int>(strlen(prompt));
  std::vector<llama_token> tokens(len + 8);
  int n = llama_tokenize(g_vocab, prompt, len, tokens.data(), static_cast<int>(tokens.size()),
                         llama_vocab_get_add_bos(g_vocab), /*parse_special=*/true);
  if (n < 0) return -2;
  tokens.resize(n);
  if (n + max_tokens >= n_ctx) return -2;

  // Keep the KV cache for the part shared with the previous prompt.
  size_t keep = 0;
  while (keep < g_cached.size() && keep < tokens.size() && g_cached[keep] == tokens[keep]) ++keep;
  if (keep == tokens.size() && keep > 0) --keep;  // at least one token to get logits from
  llama_memory_seq_rm(llama_get_memory(g_ctx), -1, static_cast<llama_pos>(keep), -1);
  g_cached.resize(keep);
  for (size_t i = keep; i < tokens.size();) {
    const int chunk = static_cast<int>(std::min<size_t>(256, tokens.size() - i));
    if (!Decode(tokens.data() + i, chunk)) {
      g_cached.clear();
      llama_memory_seq_rm(llama_get_memory(g_ctx), -1, 0, -1);
      return -3;
    }
    g_cached.insert(g_cached.end(), tokens.begin() + i, tokens.begin() + i + chunk);
    i += chunk;
  }

  std::string text;
  const int n_vocab = llama_vocab_n_tokens(g_vocab);
  for (int step = 0; step < max_tokens; ++step) {
    if (cancel != nullptr && cancel->load() != 0) return -4;
    if (std::chrono::steady_clock::now() > deadline) return -5;
    const float* logits = llama_get_logits_ith(g_ctx, -1);
    llama_token best = 0;
    for (llama_token t = 1; t < n_vocab; ++t) {
      if (logits[t] > logits[best]) best = t;
    }
    if (llama_vocab_is_eog(g_vocab, best)) break;
    char piece[64];
    const int m = llama_token_to_piece(g_vocab, best, piece, sizeof(piece), 0, false);
    if (m < 0) break;
    text.append(piece, m);
    // Check accumulated text so multi-token UTF-8 markers (U+EE00..U+EE0F) are caught.
    const size_t stop = FindStopMarker(text);
    if (stop != std::string::npos) {
      text.resize(stop);
      break;
    }
    if (!Decode(&best, 1)) {
      g_cached.clear();
      llama_memory_seq_rm(llama_get_memory(g_ctx), -1, 0, -1);
      return -3;
    }
    g_cached.push_back(best);
  }
  TrimTrailingIncompleteUtf8(&text);
  if (static_cast<int>(text.size()) >= out_cap) {
    text.resize(out_cap - 1);
    TrimTrailingIncompleteUtf8(&text);
  }
  memcpy(out, text.data(), text.size());
  out[text.size()] = '\0';
  return static_cast<int>(text.size());
}

__attribute__((visibility("default"))) void zenz_close() {
  std::lock_guard<std::mutex> lock(g_mutex);
  if (g_ctx != nullptr) llama_free(g_ctx);
  if (g_model != nullptr) llama_model_free(g_model);
  g_ctx = nullptr;
  g_model = nullptr;
  g_vocab = nullptr;
  g_cached.clear();
}

}  // extern "C"
