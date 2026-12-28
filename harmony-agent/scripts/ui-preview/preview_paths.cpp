// Linux Previewer compatibility: the previewer passes page paths relative to the module
// ("pages/Index"), while records in modules.abc carry the module prefix ("entry/ets/pages/Index").
#include <dlfcn.h>
#include <cstdio>
#include <cstdlib>
#include <string>

#define EXECUTE_MODULE_BUFFER "_ZN5panda6JSNApi19ExecuteModuleBufferEPNS_10ecmascript6EcmaVMEPKhiRKNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEEb"
extern "C" bool preview_execute(void*, const unsigned char*, int, const std::string&, bool) asm(EXECUTE_MODULE_BUFFER);
extern "C" bool preview_execute(void* vm, const unsigned char* data, int size, const std::string& path, bool merged) {
    using Execute = bool (*)(void*, const unsigned char*, int, const std::string&, bool);
    static Execute original = reinterpret_cast<Execute>(dlsym(RTLD_NEXT, EXECUTE_MODULE_BUFFER));
    if (!original) return false;
    const char* module = std::getenv("PREVIEW_MODULE");
    std::string prefix = std::string(module && *module ? module : "entry") + "/ets/";
    if (!path.empty() && path[0] != '/' && path.rfind(prefix, 0) != 0) {
        std::string corrected = prefix + path;
        std::fprintf(stderr, "[preview-shim] entry %s -> %s\n", path.c_str(), corrected.c_str());
        return original(vm, data, size, corrected, merged);
    }
    return original(vm, data, size, path, merged);
}

// SDK 26's Linux KeyboardHelper opens an X display for every CapsLock/NumLock
// query and never closes it. After ~64 letters Xvfb rejects new clients and
// the previewer interprets the error (-1) as an active CapsLock. Use the same
// XKB indicator lookup, sharing one display per input thread. Shift and all
// actual key presses still go through the SDK. libide_util already links X11.
struct _XDisplay;
struct _XkbIndicatorMapRec;
extern "C" {
_XDisplay* XOpenDisplay(const char*);
int XCloseDisplay(_XDisplay*);
unsigned long XInternAtom(_XDisplay*, const char*, int);
int XkbGetNamedIndicator(_XDisplay*, unsigned long, int*, int*, _XkbIndicatorMapRec*, int*);
}
namespace {
struct KeyboardDisplay {
    _XDisplay* display = XOpenDisplay(nullptr);
    ~KeyboardDisplay() { if (display) XCloseDisplay(display); }
};
}
class KeyboardHelper {
public:
    static short GetKeyStateByKeyName(const std::string& key);
};
short KeyboardHelper::GetKeyStateByKeyName(const std::string& key) {
    const char* indicator = key == "CapsLock" ? "Caps Lock" : key == "NumLock" ? "Num Lock" : nullptr;
    if (!indicator) return -1;
    static thread_local KeyboardDisplay keyboard;
    if (!keyboard.display) return -1;
    const auto atom = XInternAtom(keyboard.display, indicator, 0);
    int state = 0;
    XkbGetNamedIndicator(keyboard.display, atom, nullptr, &state, nullptr, nullptr);
    return state != 0;
}
