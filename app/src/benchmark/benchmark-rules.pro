# Device-generated profile descriptors must retain source names for the release R8 rewrite.
-dontobfuscate
# The isolated fixture writes one synthetic desktop cache entry before composing the real route.
-keepclassmembers class io.github.mangi.eta.agent.remote.DesktopBridge {
    *** states;
}
