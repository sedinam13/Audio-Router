package com.example.audiorouter;

interface IRouter {
    void destroy() = 16777114;
    String route(int uid, int deviceType) = 1;
    String stop() = 2;
}
