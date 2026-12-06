// Test tool: zenz_cli MODEL "katakana" ["left context"] -- greedy completion and timing.
#include <atomic>
#include <chrono>
#include <cstdio>
#include <string>
extern "C" int zenz_open(const char*, int);
extern "C" int zenz_generate(const char*, int, int, const std::atomic<int>*, char*, int);
int main(int argc, char** argv) {
  if (argc < 3) return 2;
  auto t0 = std::chrono::steady_clock::now();
  if (zenz_open(argv[1], 4) != 0) { puts("open failed"); return 1; }
  auto t1 = std::chrono::steady_clock::now();
  printf("open ms=%lld\n", (long long)std::chrono::duration_cast<std::chrono::milliseconds>(t1 - t0).count());
  std::string left = argc > 3 ? argv[3] : "";
  for (int round = 0; round < 2; ++round) {
    std::string prompt = (left.empty() ? "" : "\xEE\xB8\x82" + left) + "\xEE\xB8\x80" + argv[2] + "\xEE\xB8\x81";
    char out[1024];
    auto a = std::chrono::steady_clock::now();
    int n = zenz_generate(prompt.c_str(), 64, 5000, nullptr, out, sizeof(out));
    auto b = std::chrono::steady_clock::now();
    printf("round %d n=%d ms=%lld out=%s\n", round, n,
           (long long)std::chrono::duration_cast<std::chrono::milliseconds>(b - a).count(), out);
  }
  return 0;
}
