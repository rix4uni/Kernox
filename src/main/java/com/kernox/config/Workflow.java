package com.kernox.config;

import com.kernox.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A named list of tools that run one after another in a single terminal.
 * Shown under right-click > Extensions > Kernox.
 */
public class Workflow {

    /** Where a step gets its input from. */
    public static final String FROM_TARGETS = "targets";
    public static final String FROM_ALL = "all";

    public static class Step {
        public String id = UUID.randomUUID().toString();
        /** Id of the tool (from the Tools tab) this step runs. */
        public String toolId = "";
        /** Ticked by default in the run dialog. */
        public boolean enabled = true;
        /** FROM_TARGETS, FROM_ALL, or the id of an earlier step whose results are used. */
        public String from = FROM_TARGETS;

        public Step() {}

        public Step(String toolId, String from) {
            this.toolId = toolId;
            this.from = from;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("tool", toolId);
            m.put("enabled", enabled);
            m.put("from", from);
            return m;
        }

        public static Step fromJson(Map<String, Object> m) {
            Step s = new Step();
            s.id = Json.str(m, "id", s.id);
            s.toolId = Json.str(m, "tool", "");
            s.enabled = Json.bool(m, "enabled", true);
            s.from = Json.str(m, "from", FROM_TARGETS);
            return s;
        }
    }

    public String id = UUID.randomUUID().toString();
    public String name = "New workflow";
    public String icon = "kernox";
    public String description = "";
    public List<Step> steps = new ArrayList<>();

    public Step step(String stepId) {
        for (Step s : steps) if (s.id.equals(stepId)) return s;
        return null;
    }

    public Workflow copy() {
        Workflow w = fromJson(toJson());
        w.id = UUID.randomUUID().toString();
        // new step ids, keeping "results of step X" links pointing at the copies
        Map<String, String> ids = new LinkedHashMap<>();
        for (Step s : w.steps) {
            String nid = UUID.randomUUID().toString();
            ids.put(s.id, nid);
            s.id = nid;
        }
        for (Step s : w.steps) if (ids.containsKey(s.from)) s.from = ids.get(s.from);
        return w;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("icon", icon);
        m.put("description", description);
        List<Object> list = new ArrayList<>();
        for (Step s : steps) list.add(s.toJson());
        m.put("steps", list);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static Workflow fromJson(Map<String, Object> m) {
        Workflow w = new Workflow();
        w.id = Json.str(m, "id", w.id);
        w.name = Json.str(m, "name", w.name);
        w.icon = Json.str(m, "icon", w.icon);
        w.description = Json.str(m, "description", "");
        List<Object> list = Json.list(m, "steps");
        if (list != null) for (Object o : list) if (o instanceof Map) w.steps.add(Step.fromJson((Map<String, Object>) o));
        return w;
    }

    @Override public String toString() { return name; }
}
