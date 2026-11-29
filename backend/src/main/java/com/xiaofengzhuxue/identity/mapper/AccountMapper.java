package com.xiaofengzhuxue.identity.mapper;

import com.xiaofengzhuxue.identity.entity.AccountCredentials;
import com.xiaofengzhuxue.identity.entity.PermissionGrant;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AccountMapper {
    String ACCOUNT = """
            SELECT u.id, u.password_hash, u.display_name, u.status, u.session_version,
                   COALESCE(s.qualification_status, eu.qualification_status) AS qualification_status,
                   em.unit_id
            FROM sys_user u
            LEFT JOIN student s ON s.user_id = u.id
            LEFT JOIN employer_member em ON em.user_id = u.id AND em.status = 'ACTIVE'
            LEFT JOIN employer_unit eu ON eu.id = em.unit_id
            """;

    @Select(ACCOUNT + " WHERE u.username = #{username}")
    AccountCredentials findByUsername(@Param("username") String username);

    @Select(ACCOUNT + " WHERE u.id = #{accountId}")
    AccountCredentials findById(@Param("accountId") long accountId);

    @Select("""
            SELECT r.role_code
            FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = #{accountId} AND r.status = 'ACTIVE'
            ORDER BY r.id
            """)
    List<String> roles(@Param("accountId") long accountId);

    @Select("""
            SELECT r.role_code, p.permission_code, p.name, p.kind, p.menu_route, rp.data_scope
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.status = 'ACTIVE'
            JOIN sys_role_permission rp ON rp.role_id = r.id
            JOIN sys_permission p ON p.id = rp.permission_id
            WHERE ur.user_id = #{accountId}
            ORDER BY p.id, r.id
            """)
    List<PermissionGrant> permissions(@Param("accountId") long accountId);

    @Insert("""
            INSERT INTO sys_user (username, password_hash, display_name)
            VALUES (#{username}, #{passwordHash}, '系统管理员')
            """)
    void insertAdmin(@Param("username") String username, @Param("passwordHash") String passwordHash);

    @Insert("""
            INSERT INTO sys_user_role (user_id, role_id)
            SELECT u.id, r.id FROM sys_user u CROSS JOIN sys_role r
            WHERE u.username = #{username} AND r.role_code = 'ADMIN'
            """)
    int grantAdminRole(@Param("username") String username);

    @Insert("""
            INSERT INTO sys_user (username, password_hash, display_name)
            VALUES (#{username}, #{passwordHash}, #{displayName})
            """)
    void insertAccount(@Param("username") String username, @Param("passwordHash") String passwordHash,
                       @Param("displayName") String displayName);

    @Insert("""
            INSERT INTO sys_user_role (user_id, role_id)
            SELECT #{accountId}, r.id FROM sys_role r WHERE r.role_code = #{role} AND r.status = 'ACTIVE'
            """)
    int grantRole(@Param("accountId") long accountId, @Param("role") String role);
}
