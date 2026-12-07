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
public class MonthlySummaryEntity {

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

    private Integer month; // 1 a 12
    private Integer year;  // Ex: 2026

    private Double averageCommunication;
    private Double averageMobility;
    private Double averageMemory;

    private Integer countAnimo = 0;
    private Integer countFeliz = 0;
    private Integer countApatia = 0;
    private Integer countRaiva = 0;
    private Integer countTriste = 0;

    private LocalDateTime createdAt = LocalDateTime.now();
}