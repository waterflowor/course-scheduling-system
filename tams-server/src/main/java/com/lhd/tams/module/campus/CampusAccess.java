package com.lhd.tams.module.campus;

import com.lhd.tams.common.exception.BusinessException;
import com.lhd.tams.common.model.ApiResult;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;

import static com.lhd.tams.module.campus.CampusIdentity.Role;
import static com.lhd.tams.module.campus.CampusIdentity.User;

@Configuration
public class CampusAccess implements WebMvcConfigurer, HandlerInterceptor {
    static final String USER = CampusAccess.class.getName() + ".user";
    private final ObjectProvider<CampusIdentity> identities;
    private final JdbcTemplate jdbc;
    private final boolean demoEnabled;
    private final com.fasterxml.jackson.databind.ObjectMapper json;

    public CampusAccess(ObjectProvider<CampusIdentity> identities, JdbcTemplate jdbc,
                        @Value("${campus.demo-login:false}") boolean demoEnabled,
                        com.fasterxml.jackson.databind.ObjectMapper json) {
        this.identities = identities;
        this.jdbc = jdbc;
        this.demoEnabled = demoEnabled;
        this.json = json;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/campus/**", "/course-scheduling/**", "/report/**",
                "/teacher/**", "/classroom/**", "/classes/**", "/course/**", "/color/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("POST".equals(request.getMethod()) && "/campus/session/demo".equals(path)) {
            return true;
        }
        User user = identities.orderedStream()
                .map(identity -> identity.authenticate(request))
                .filter(Optional::isPresent).map(Optional::get).findFirst().orElse(null);
        if (user == null && demoEnabled && request.getSession(false) != null) {
            user = (User) request.getSession(false).getAttribute(USER);
        }
        if (user == null) {
            return reject(response, 401, "请先登录");
        }
        request.setAttribute(USER, user);
        if (!path.startsWith("/campus/") && user.getRole() != Role.SCHEDULER
                && !(path.endsWith("/list/ref") && "GET".equals(request.getMethod()))) {
            audit(user, "ACCESS_DENIED", null);
            return reject(response, 403, "当前角色无权访问该功能");
        }
        return true;
    }

    User user(HttpServletRequest request, Role... roles) {
        User user = (User) request.getAttribute(USER);
        for (Role role : roles) {
            if (user.getRole() == role) {
                return user;
            }
        }
        denied(user);
        throw new IllegalStateException("Unreachable");
    }

    void denied(User user) {
        org.slf4j.LoggerFactory.getLogger(CampusAccess.class).warn("Access denied for {}", user.getSubject());
        throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "当前角色无权操作此数据");
    }

    void audit(User user, String action, Long id) {
        jdbc.update("insert into t_scheduling_audit(actor, action, target_id) values (?,?,?)",
                user.getSubject(), action, id);
    }

    java.util.List<java.util.Map<String, Object>> recentAudit() {
        return jdbc.queryForList("select * from t_scheduling_audit order by id desc limit 500");
    }

    User demo(HttpServletRequest request, Role role, String college, Long teacherId) {
        if (!demoEnabled) {
            throw new BusinessException("演示登录未启用，请通过学校统一身份认证登录");
        }
        if (role == Role.SECRETARY && (college == null || college.trim().isEmpty() || college.length() > 100)) {
            throw new BusinessException("请输入所属学院");
        }
        if (role == Role.TEACHER && (teacherId == null || jdbc.queryForObject(
                "select count(*) from t_teacher where id=? and enable_state=1", Integer.class, teacherId) == 0)) {
            throw new BusinessException("请选择有效的教师编号");
        }
        HttpSession oldSession = request.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }
        User user = new User("demo-" + role + (teacherId == null ? "" : "-" + teacherId), role, college, teacherId);
        request.getSession().setAttribute(USER, user);
        return user;
    }

    private boolean reject(HttpServletResponse response, int status, String msg) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), new ApiResult<>(msg));
        return false;
    }
}
