package ajudavcapi.domain.entity;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(of = "id")
public class ActivityLogEntity {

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
    private String title;
    private String description;
    private LocalDateTime activityDate;
    private String status = "PENDING";
    private String category;
    private LocalDateTime createdAt = LocalDateTime.now();
}