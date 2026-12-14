package vn.edu.library.common.dto;

import vn.edu.library.common.protocol.Role;

public class UserDto {
    private long id;
    private String username;
    private String fullName;
    private String email;
    private String phone;
    private Role role;
    private boolean locked;
    private long totalUnpaidFine;
    private String createdAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }

    public long getTotalUnpaidFine() { return totalUnpaidFine; }
    public void setTotalUnpaidFine(long totalUnpaidFine) { this.totalUnpaidFine = totalUnpaidFine; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
