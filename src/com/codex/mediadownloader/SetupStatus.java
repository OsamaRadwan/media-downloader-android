package com.codex.mediadownloader;

/** Turn verified outcomes into guidance for the affected workflow only. */
final class SetupStatus {
    static final String READY = "Ready", PARTIAL = "Partially supported",
        DISCOVERING = "Discovering", SETUP = "Needs observation", VERIFY = "Verification required", REPAIR = "Repair required",
        UNAVAILABLE = "Temporarily unavailable", RESOLVER = "Media resolver required",
        UNSUPPORTED = "Unsupported workflow", DISABLED = "Disabled";

    final String title, action;
    private SetupStatus(String title, String action) {
        this.title = title;
        this.action = action;
    }

    SetupStatus coverage(boolean missingTypes, WorkflowProgress.Level learned, boolean proposed) {
        if (READY.equals(title) && missingTypes)
            return new SetupStatus(PARTIAL, "Some media types still need a new download on this device.");
        if (VERIFY.equals(title) && !proposed && learned == WorkflowProgress.Level.OBSERVED)
            return new SetupStatus(DISCOVERING, "Show Share on the selected item to continue.");
        if (VERIFY.equals(title) && !proposed && learned == WorkflowProgress.Level.ACTION)
            return new SetupStatus(DISCOVERING, "The sharing menu opened. Verify its link or image next.");
        return this;
    }

    static SetupStatus assess(boolean installed, boolean enabled, boolean access, boolean overlay,
            boolean verified, boolean candidate, boolean testing, boolean current, String reason) {
        if (!enabled) return new SetupStatus(DISABLED, "Enable the integration to use the download button.");
        if (!installed) return new SetupStatus(UNAVAILABLE, "Install or enable this application first.");
        if (!access) return new SetupStatus(UNAVAILABLE, "Enable Media Downloader in Accessibility.");
        if (!overlay) return new SetupStatus(UNAVAILABLE, "Allow display over other apps.");
        if (testing) return new SetupStatus(VERIFY, "Waiting for a new file to finish saving.");
        switch (reason) {
            case "resolver_required": return new SetupStatus(RESOLVER,
                "We found a link. This version can’t extract media from that provider.");
            case "unsupported_url": return new SetupStatus(RESOLVER,
                "This link is for another provider. Set up the correct sharing route.");
            case "unsupported_workflow": case "unsupported_kind":
                return new SetupStatus(UNSUPPORTED, "Choose a supported sharing option or media type.");
            case "unidentified_media": case "ambiguous_target": case "ambiguous_owner": case "media_changed":
                return new SetupStatus(VERIFY, "Keep one photo or video in view and try again.");
            case "active": case "saved":
                return new SetupStatus(verified && current && !candidate ? READY : VERIFY,
                    "This item is already in Downloads. Test with a different item.");
            case "missing_menu_control": case "timeout": case "ambiguous_payload":
                return new SetupStatus(REPAIR, "Show Copy link or choose Media Downloader in Android sharing.");
            case "missing_control": case "changed_before_action": case "action_failed":
                return new SetupStatus(REPAIR, "Show Share or More on the item. Repair that control if it moved.");
            case "permission": case "unavailable": case "target_obscured": case "unexpected_window":
                return new SetupStatus(UNAVAILABLE, "Return to the item and uncover its Share button.");
            case "extraction_failed": return new SetupStatus(UNAVAILABLE,
                "The link worked, but we couldn’t read the media. Try another accessible item.");
            case "transfer_failed": case "queue_failed": return new SetupStatus(UNAVAILABLE,
                "The file could not be saved. Check free space and try again.");
            case "interrupted": case "cancelled": case "destroyed": case "verification_required":
                return new SetupStatus(VERIFY, "Resume setup with a new item to verify the download.");
            case "": break;
            default: return new SetupStatus(UNAVAILABLE, "Try the test again or share the item manually.");
        }
        if (verified && !current) return new SetupStatus(VERIFY,
            "The app or device changed. Verify these controls on your current layout.");
        if (verified && candidate) return new SetupStatus(PARTIAL,
            "The working setup is saved. Test the proposed change with a new item.");
        if (verified) return new SetupStatus(READY, "A new file was saved on this device.");
        if (candidate) return new SetupStatus(VERIFY, "Run a test with a new item on this device.");
        return new SetupStatus(SETUP, "Open a representative photo or video to start.");
    }
}
