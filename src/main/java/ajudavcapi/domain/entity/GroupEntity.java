package ajudavcapi.domain.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import ajudavcapi.domain.enums.GroupStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GroupEntity {

    private Long id;

    private String name;

    private String inviteCode;

    private PatientEntity patient;

    private UserEntity leader;

    private List<GroupMemberEntity> members = new ArrayList<>();

    private GroupStatus status = GroupStatus.ACTIVE;

    private LocalDateTime archivedAt;

    public void archive() {
        this.status = GroupStatus.ARCHIVED;
        this.archivedAt = LocalDateTime.now();
    }

    /** Mantém os dois lados do OneToOne sincronizados. */
    public void setPatient(PatientEntity patient) {
        if (this.patient != null && this.patient != patient) {
            this.patient.setGroup(null);
        }

        this.patient = patient;

        if (patient != null) {
            patient.setGroup(this);
        }
    }

    public void addMember(GroupMemberEntity member) {
        if (member == null) {
            return;
        }

        boolean alreadyAdded = members.stream()
                .anyMatch(existing -> existing == member
                        || (existing.getUser() != null
                                && member.getUser() != null
                                && existing.getUser().getId() != null
                                && existing.getUser().getId().equals(member.getUser().getId())));

        if (!alreadyAdded) {
            members.add(member);
            member.setGroup(this);
        }
    }

    public void removeMember(GroupMemberEntity member) {
        if (member == null) {
            return;
        }

        if (members.removeIf(existing -> existing == member)) {
            member.setGroup(null);
        }
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode != null ? inviteCode.toUpperCase().trim() : null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null) {
            return false;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return id != null && id.equals(((GroupEntity) o).getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
