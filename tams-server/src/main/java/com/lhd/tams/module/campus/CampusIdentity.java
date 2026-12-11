package com.lhd.tams.module.campus;

import lombok.Value;

import javax.servlet.http.HttpServletRequest;
import java.util.Optional;

/** Adapter for an institution's trusted authentication and role mapping. */
public interface CampusIdentity {
    Optional<User> authenticate(HttpServletRequest request);

    enum Role {
        SCHEDULER, SECRETARY, TEACHER, ADMIN
    }

    @Value
    class User implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        String subject;
        Role role;
        String college;
        Long teacherId;
    }
}
