package com.codex.mediadownloader;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/** Evidence for one original post explicitly embedded in the selected reshare. */
final class FacebookOriginal {
    private final Set<String> keys = new HashSet<>();
    private String number = "";
    private boolean inconsistent;

    String number() { return number; }
    boolean present() { return !keys.isEmpty(); }

    /** Two projections may have different permalink tokens. A shared object ID
     * or exact permalink can link them, but cannot override two distinct numbers. */
    boolean include(JSONObject record) {
        if (record == null) return false;
        Set<String> facts = new HashSet<>();
        String id = FacebookPage.value(record, "id");
        if (FacebookLinks.mediaId(id)) facts.add("node:" + id);
        String post = FacebookPage.value(record, "post_id", "story_fbid", "legacy_fbid");
        if (post.isEmpty()) post = id;
        boolean numeric = post.matches("[1-9][0-9]{4,24}");
        if (numeric || post.startsWith("pfbid") && FacebookLinks.mediaId(post))
            facts.add("post:" + post);
        String candidate = numeric ? post : "";
        for (String name : new String[]{"url", "permalink_url"}) {
            String url = FacebookPage.value(record, name);
            FacebookLinks.Link named = url.isEmpty() ? null : FacebookLinks.parse(url);
            if (named == null || named.kind != FacebookLinks.Kind.POST) continue;
            facts.add("post:" + named.id);
            if (named.id.startsWith("pfbid")) continue;
            if (!candidate.isEmpty() && !candidate.equals(named.id)) inconsistent = true;
            candidate = named.id;
        }
        if (facts.isEmpty()) return false;
        if (!number.isEmpty() && !candidate.isEmpty() && !number.equals(candidate)) inconsistent = true;
        if (present() && Collections.disjoint(keys, facts)) inconsistent = true;
        if (inconsistent || keys.size() + facts.size() > 64) {
            inconsistent = true;
            return false;
        }
        keys.addAll(facts);
        if (!candidate.isEmpty()) number = candidate;
        return true;
    }

    boolean conflict() { return inconsistent; }
}
