package ajudavcapi.domain.dto.sync;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import ajudavcapi.domain.entity.ActivityLogEntity;
import ajudavcapi.domain.entity.CalendarEventEntity;
import ajudavcapi.domain.entity.DeviceToken;
import ajudavcapi.domain.entity.DiseaseEntity;
import ajudavcapi.domain.entity.GroupEntity;
import ajudavcapi.domain.entity.GroupMemberEntity;
import ajudavcapi.domain.entity.MonthlySummaryEntity;
import ajudavcapi.domain.entity.PatientEntity;
import ajudavcapi.domain.entity.StrokeEntity;
import ajudavcapi.domain.entity.UserEntity;
import ajudavcapi.domain.entity.WeeklyProgressEntity;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CareSnapshotPayload {
    private Integer schemaVersion;
    private String version;
    private OffsetDateTime exportedAt;
    private String deviceId;
    private String sha256;
    private CareSnapshotData data = new CareSnapshotData();

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CareSnapshotData {
        private List<UserEntity> users = new ArrayList<>();
        private List<GroupEntity> groups = new ArrayList<>();
        private List<GroupMemberEntity> groupMembers = new ArrayList<>();
        private List<PatientEntity> patients = new ArrayList<>();
        private List<StrokeEntity> strokes = new ArrayList<>();
        private List<DiseaseEntity> diseases = new ArrayList<>();
        private List<CalendarEventEntity> calendarEvents = new ArrayList<>();
        private List<ActivityLogEntity> activityLogs = new ArrayList<>();
        private List<WeeklyProgressEntity> weeklyProgress = new ArrayList<>();
        private List<MonthlySummaryEntity> monthlySummaries = new ArrayList<>();
        private List<DeviceToken> deviceTokens = new ArrayList<>();
    }
}