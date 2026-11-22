package com.kernox.core;

import burp.api.montoya.core.Range;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.MessageEditorHttpRequestResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** What the user right-clicked: selected items plus an optional text selection in an editor. */
public final class InvocationContext {
    public final List<Target> targets;
    public final String selection;
    /** Raw request with the selected bytes replaced by FUZZ (only when the selection is in a request). */
    public final byte[] fuzzRequest;
    public final String source;

    public InvocationContext(List<Target> targets, String selection, byte[] fuzzRequest, String source) {
        this.targets = Collections.unmodifiableList(new ArrayList<>(targets));
        this.selection = selection;
        this.fuzzRequest = fuzzRequest;
        this.source = source;
    }

    public static InvocationContext empty() {
        return new InvocationContext(Collections.emptyList(), null, null, "none");
    }

    public static InvocationContext example() {
        Target t = Target.example();
        String req = new String(t.request, StandardCharsets.ISO_8859_1);
        byte[] fuzz = req.replace("id=1", "id=FUZZ").getBytes(StandardCharsets.ISO_8859_1);
        return new InvocationContext(Collections.singletonList(t), "https://app.example.com/login", fuzz, "example");
    }

    public static InvocationContext from(ContextMenuEvent event) {
        List<HttpRequestResponse> items = new ArrayList<>();
        try {
            items.addAll(event.selectedRequestResponses());
        } catch (Exception ignored) { }

        String selection = null;
        byte[] fuzz = null;
        Optional<MessageEditorHttpRequestResponse> editor = event.messageEditorRequestResponse();
        if (editor.isPresent()) {
            MessageEditorHttpRequestResponse m = editor.get();
            HttpRequestResponse rr = m.requestResponse();
            if (items.isEmpty() && rr != null) items.add(rr);
            Optional<Range> range = m.selectionOffsets();
            if (rr != null && range.isPresent()) {
                int start = range.get().startIndexInclusive();
                int end = range.get().endIndexExclusive();
                boolean inRequest = m.selectionContext() == MessageEditorHttpRequestResponse.SelectionContext.REQUEST;
                byte[] src = null;
                if (inRequest) {
                    src = rr.request().toByteArray().getBytes();
                } else if (rr.response() != null) {
                    src = rr.response().toByteArray().getBytes();
                }
                if (src != null && start >= 0 && end <= src.length && end > start) {
                    selection = new String(Arrays.copyOfRange(src, start, end), StandardCharsets.UTF_8);
                    if (inRequest) {
                        byte[] marker = "FUZZ".getBytes(StandardCharsets.ISO_8859_1);
                        fuzz = new byte[src.length - (end - start) + marker.length];
                        System.arraycopy(src, 0, fuzz, 0, start);
                        System.arraycopy(marker, 0, fuzz, start, marker.length);
                        System.arraycopy(src, end, fuzz, start + marker.length, src.length - end);
                    }
                }
            }
        }

        List<Target> targets = new ArrayList<>();
        for (HttpRequestResponse rr : items) {
            try {
                if (rr != null && rr.request() != null) targets.add(Target.from(rr));
            } catch (Exception ignored) { }
        }
        String source;
        try {
            source = event.toolType().toolName();
        } catch (Exception e) {
            source = "Burp";
        }
        return new InvocationContext(targets, selection, fuzz, source);
    }

    public boolean hasSelection() {
        return selection != null && !selection.isBlank();
    }
}
