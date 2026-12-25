# Source only. No device commands or process termination.
eta_host_exited() {
    local target=$1 stat
    [[ "$target" =~ ^[1-9][0-9]*$ ]] || return 1
    if ! kill -0 "$target" 2>/dev/null; then return 0; fi
    stat=$(ps -p "$target" -o stat= 2>/dev/null | awk '{print $1}') || return 1
    [[ "$stat" == Z* ]]
}
