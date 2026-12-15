package com.ytdd9527.networksexpansion.implementation;

/** Classpath fixture only. Loading the actual class initializer would start gameplay services. */
public final class ExpansionItems {
    static {
        System.setProperty("jeg.test.expansionInitialized", "true");
    }
}
