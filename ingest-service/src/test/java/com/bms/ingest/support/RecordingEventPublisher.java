package com.bms.ingest.support;

import com.bms.ingest.app.ChangeEventPublisher;
import com.bms.ingest.domain.PointChange;
import java.util.ArrayList;
import java.util.List;

/** 测试用事件发布器：按项目记录事件。 */
public class RecordingEventPublisher implements ChangeEventPublisher {

    private final List<PointChange> changes = new ArrayList<>();

    private final List<Long> projects = new ArrayList<>();

    @Override
    public void publish(long projectId, List<PointChange> batch) {
        changes.addAll(batch);
        projects.add(projectId);
    }

    public List<PointChange> changes() {
        return changes;
    }

    public List<Long> projects() {
        return projects;
    }
}
