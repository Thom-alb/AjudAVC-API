package ajudavcapi.domain.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import ajudavcapi.domain.enums.GroupRole;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserEntity implements UserDetails, Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private boolean active = true;

    private String name;

    private String email;

    private String password;


    private String provider = "LOCAL";

    private GroupRole role = GroupRole.MEMBER;

    public UserEntity(String name, String email, String password, GroupRole role) {
        this.name = name;
        this.email = email;
        this.password = password;
        this.role = role;
    }

    private GroupEntity group;

    private List<ActivityLogEntity> activities = new ArrayList<>();

    private LocalDateTime createdAt;

    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.provider == null) {
            this.provider = "LOCAL";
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
        UserEntity that = (UserEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
    // SPRING SECURITY e USER DETAILS

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (this.role == GroupRole.LEADER) {
            return List.of(
                    new SimpleGrantedAuthority("ROLE_LEADER"),
                    new SimpleGrantedAuthority("ROLE_MEMBER"));
        }
        return List.of(new SimpleGrantedAuthority("ROLE_MEMBER"));
    }

    @Override
    public String getUsername() {
        return this.email;
    }

    @Override
    public String getPassword() {
        return this.password;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return this.active;
    }
}
