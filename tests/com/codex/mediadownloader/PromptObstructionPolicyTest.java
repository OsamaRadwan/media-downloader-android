package com.codex.mediadownloader;

public final class PromptObstructionPolicyTest {
    public static void main(String[] args) {
        check(PromptObstructionPolicy.isPrompt(0, 0, 1080, 2400,
            126, 715, 953, 1684, 2, 0, 5, 2), "centered RedNote consent panel");
        check(!PromptObstructionPolicy.isPrompt(0, 0, 1080, 2400,
            0, 0, 1080, 2400, 2, 0, 5, 2), "full screen is not a prompt");
        check(!PromptObstructionPolicy.isPrompt(0, 0, 1080, 2400,
            126, 715, 953, 1684, 2, 1, 5, 2), "active control outside panel");
        check(!PromptObstructionPolicy.isPrompt(0, 0, 1080, 2400,
            126, 715, 953, 1684, 2, 0, 5, 0), "actions are not panel choices");
        System.out.println("PromptObstructionPolicyTest passed");
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
