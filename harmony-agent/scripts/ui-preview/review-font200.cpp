// Supplemental Linux visual reviews. Configure the real ArkUI pipeline once,
// before the first frame. The default preview test environment never loads this.
#include <cstdio>
#include <dlfcn.h>
#include <cstdlib>
#define FIRST_FRAME "_ZN4OHOS3Ace12PipelineBase12OnVsyncEventEmm"
#define SET_SCALE "_ZN4OHOS3Ace12PipelineBase12SetFontScaleEf"
extern "C" void visual_review(void*,unsigned long,unsigned long) asm(FIRST_FRAME);
extern "C" void visual_review(void* pipeline,unsigned long stamp,unsigned long frame){
  using VSync=void(*)(void*,unsigned long,unsigned long);
  static auto next=reinterpret_cast<VSync>(dlsym(RTLD_NEXT,FIRST_FRAME));
  static thread_local void* configured=nullptr;
  if(configured!=pipeline){
    configured=pipeline;
    auto set=reinterpret_cast<void(*)(void*,float)>(dlsym(RTLD_NEXT,SET_SCALE));
    if(!set)std::abort();
    set(pipeline,2.0f);
    std::fprintf(stderr,"[visual-review] ArkUI pipeline font scale 2.0\n");
  }
  next(pipeline,stamp,frame);
}
