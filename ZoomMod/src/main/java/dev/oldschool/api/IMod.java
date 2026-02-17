package dev.oldschool.api;

public interface IMod {
    void onInit(Object minecraft) throws Exception;
    void onTick(Object minecraft) throws Exception;
}
