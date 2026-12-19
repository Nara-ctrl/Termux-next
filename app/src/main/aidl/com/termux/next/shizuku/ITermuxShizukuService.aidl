package com.termux.next.shizuku;

interface ITermuxShizukuService {
    void destroy() = 16777114;
    String execCommand(String id, String command, String cwd) = 1;
    String[] listDirs(String path) = 2;
    oneway void cancelRunning(String id) = 3;
    int getUid() = 4;
}