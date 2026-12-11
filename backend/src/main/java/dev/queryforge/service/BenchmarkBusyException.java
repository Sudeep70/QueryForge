package dev.queryforge.service;

public class BenchmarkBusyException extends RuntimeException {
    public BenchmarkBusyException() {
        super("Another benchmark is running. Please wait a few seconds and retry.");
    }
}
