package ajudavcapi.domain.entity;

import java.time.LocalDateTime;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class WeeklyProgressEntity {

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

    private Integer month;
    private Integer year;

    @Min(1)
    @Max(4)
    private Integer weekOfMonth;

    @Min(1)
    @Max(10)
    private Integer communicationScore;

    @Min(1)
    @Max(10)
    private Integer mobilityScore;

    @Min(1)
    @Max(10)
    private Integer memoryScore;

    private Integer countAnimo = 0;
    private Integer countFeliz = 0;
    private Integer countApatia = 0;
    private Integer countRaiva = 0;
    private Integer countTriste = 0;

    private String description;
    private LocalDateTime createdAt = LocalDateTime.now();

    public void ensureCreatedAt() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        WeeklyProgressEntity that = (WeeklyProgressEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}