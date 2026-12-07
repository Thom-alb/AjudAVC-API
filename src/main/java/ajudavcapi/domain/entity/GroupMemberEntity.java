package ajudavcapi.domain.entity;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import ajudavcapi.domain.enums.GroupRole;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GroupMemberEntity {

    private Long id;

    @JsonIgnore
    private GroupEntity group;

    @JsonProperty("groupId")
    public Long getGroupId() {
        return this.group != null ? this.group.getId() : null;
    }

    @JsonProperty("groupId")
    public void setGroupId(Long groupId) {
        if (groupId != null) {
            if (this.group == null) {
                this.group = new GroupEntity();
            }
            this.group.setId(groupId);
        }
    }

    private UserEntity user;

    private GroupRole role;

    private LocalDateTime joinedAt = LocalDateTime.now();

    private boolean canEditRoutine = false;

    private boolean canEditProgress = false;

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
        return id != null && id.equals(((GroupMemberEntity) o).getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
