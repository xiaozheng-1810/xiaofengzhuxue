package com.xiaofengzhuxue.identity.mapper;

import com.xiaofengzhuxue.identity.entity.AccountCredentials;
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

    record AccessRow(String displayName, String qualificationStatus, Long unitId, Long studentId, Long roleId, String roleCode,
                     String permissionCode, String name, String kind, String menuRoute, String dataScope) {}

    @Select("""
            SELECT u.display_name, COALESCE(s.qualification_status,eu.qualification_status) AS qualification_status,
                   em.unit_id,s.id AS student_id,r.id AS role_id,r.role_code,p.permission_code,p.name,p.kind,p.menu_route,rp.data_scope
            FROM sys_user u
            LEFT JOIN student s ON s.user_id=u.id
            LEFT JOIN employer_member em ON em.user_id=u.id AND em.status='ACTIVE'
            LEFT JOIN employer_unit eu ON eu.id=em.unit_id
            LEFT JOIN sys_user_role ur ON ur.user_id=u.id
            LEFT JOIN sys_role r ON r.id=ur.role_id AND r.status='ACTIVE'
            LEFT JOIN sys_role_permission rp ON rp.role_id=r.id
            LEFT JOIN sys_permission p ON p.id=rp.permission_id
            WHERE u.id=#{accountId} AND u.status='ACTIVE' AND u.session_version=#{version}
            ORDER BY p.id,r.id
            """)
    List<AccessRow> access(long accountId, long version);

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
