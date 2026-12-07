package ajudavcapi.domain.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PatientEntity {

    private Long id;
    private String name;
    private LocalDate birthDate;
    private String importantDescription;

    private List<StrokeEntity> strokes = new ArrayList<>();
    private List<DiseaseEntity> diseases = new ArrayList<>();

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

    @JsonIgnore
    private UserEntity user;

    @JsonProperty("userId")
    public Long getUserId() {
        return this.user != null ? this.user.getId() : null;
    }

    @JsonProperty("userId")
    public void setUserId(Long userId) {
        if (userId != null) {
            if (this.user == null) {
                this.user = new UserEntity();
            }
            this.user.setId(userId);
        }
    }

    private LocalDateTime createdAt = LocalDateTime.now();

    public void ensureCreatedAt() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    public void addStroke(StrokeEntity stroke) {
        if (stroke == null) {
            return;
        }

        if (stroke.getPatient() != null && stroke.getPatient() != this) {
            throw new IllegalArgumentException(
                    "Este AVC já está associado a outro paciente.");
        }

        boolean alreadyAdded = strokes.stream().anyMatch(existing -> existing == stroke);

        if (!alreadyAdded) {
            strokes.add(stroke);
        }

        stroke.setPatient(this);
    }

    public void removeStroke(StrokeEntity stroke) {
        if (stroke == null) {
            return;
        }

        strokes.removeIf(existing -> existing == stroke);
        stroke.setPatient(null);
    }

    public void addDisease(DiseaseEntity disease) {
        if (disease == null) {
            return;
        }

        if (disease.getPatient() != null && disease.getPatient() != this) {
            throw new IllegalArgumentException(
                    "Esta doença já está associada a outro paciente.");
        }

        boolean alreadyAdded = diseases.stream().anyMatch(existing -> existing == disease);

        if (!alreadyAdded) {
            diseases.add(disease);
        }

        disease.setPatient(this);
    }

    public void removeDisease(DiseaseEntity disease) {
        if (disease == null) {
            return;
        }

        diseases.removeIf(existing -> existing == disease);
        disease.setPatient(null);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        PatientEntity that = (PatientEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}