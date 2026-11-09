// Supervisor for APK-installed executables and their PTY descendants.
#include <sys/prctl.h>
#include <sys/wait.h>
#include <signal.h>
#include <unistd.h>
#include <cerrno>
#include <cstdio>
#include <dirent.h>
#include <vector>
#include <string>
#include <chrono>
static volatile sig_atomic_t stopping = 0;
static volatile sig_atomic_t resized = 0;
static void resize(int) { resized = 1; }
static void stop(int) { stopping = 1; }
static void descendants(pid_t pid, std::vector<pid_t>& result) {
    auto tasks = "/proc/" + std::to_string(pid) + "/task";
    if (auto dir = opendir(tasks.c_str())) {
        while (auto task = readdir(dir)) {
            if (task->d_name[0] == '.') continue;
            auto path = tasks + "/" + task->d_name + "/children";
            if (auto f = fopen(path.c_str(), "r")) {
                int child;
                while (fscanf(f, "%d", &child) == 1) { result.push_back(child); descendants(child, result); }
                fclose(f);
            }
        }
        closedir(dir);
    }
}
int main(int argc, char** argv) {
    if (argc < 2) return 64;
    auto parent = getppid();
    struct sigaction action{}; action.sa_handler = stop; sigemptyset(&action.sa_mask);
    sigaction(SIGTERM, &action, nullptr); sigaction(SIGHUP, &action, nullptr);
    if (prctl(PR_SET_CHILD_SUBREAPER, 1) || prctl(PR_SET_PDEATHSIG, SIGTERM)) return 70;
    if (getppid() != parent) return 70;
    struct sigaction resize_action{}; resize_action.sa_handler = resize; sigemptyset(&resize_action.sa_mask);
    sigaction(SIGWINCH, &resize_action, nullptr);
    auto child = fork();
    if (child < 0) return 71;
    if (!child) {
        signal(SIGTERM, SIG_DFL); signal(SIGHUP, SIG_DFL);
        // Inherit the PTY session and controlling terminal from Termux JNI.
        if (prctl(PR_SET_PDEATHSIG, SIGTERM) || getppid() == 1) _exit(71);
        auto executable = argv[1]; argv[1] = const_cast<char*>("vtm-tile");
        execv(executable, argv + 1);
        perror("exec vtm-tile"); _exit(127);
    }
    close(0); close(1); close(2);
    int status = 0;
    while (!stopping) {
        if (resized) { resized = 0; kill(child, SIGWINCH); }
        auto r = waitpid(child, &status, WNOHANG);
        if (r == child || (r < 0 && errno != EINTR)) break;
        usleep(20000);
    }
    auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(3);
    do {
        std::vector<pid_t> children; descendants(getpid(), children);
        for (auto pid : children) kill(pid, SIGTERM);
        while (waitpid(-1, nullptr, WNOHANG) > 0) {}
        if (children.empty()) break;
        usleep(20000);
    } while (std::chrono::steady_clock::now() < deadline);
    for (int n = 0; n < 10; ++n) {
        std::vector<pid_t> children; descendants(getpid(), children);
        for (auto pid : children) kill(pid, SIGKILL);
        while (waitpid(-1, nullptr, WNOHANG) > 0) {}
        if (children.empty()) break;
        usleep(20000);
    }
    return stopping ? 0 : WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
}
