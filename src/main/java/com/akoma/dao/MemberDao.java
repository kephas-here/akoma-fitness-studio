package com.akoma.dao;

import com.akoma.model.Member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class MemberDao {

    private static final String COLUMNS =
            "member_id, full_name, email, phone, joined_on, is_active";

    private final Connection connection;

    public MemberDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    public Member create(Member member) throws SQLException {
        String sql = "INSERT INTO member (full_name, email, phone, joined_on, is_active) "
                + "VALUES (?, ?, ?, ?, ?) RETURNING " + COLUMNS;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, member.fullName());
            ps.setString(2, member.email());
            ps.setString(3, member.phone());
            ps.setObject(4, member.joinedOn() != null ? member.joinedOn() : LocalDate.now());
            ps.setBoolean(5, member.active());
            try (ResultSet rs = ps.executeQuery()) {
                JdbcRows.requireRow(rs, "INSERT INTO member");
                return map(rs);
            }
        }
    }

    public Optional<Member> findById(int memberId) throws SQLException {
        return findOne("SELECT " + COLUMNS + " FROM member WHERE member_id = ?", memberId);
    }

    // ?::citext keeps the match case-insensitive; a text parameter would compare case-sensitively.
    public Optional<Member> findByEmail(String email) throws SQLException {
        return findOne("SELECT " + COLUMNS + " FROM member WHERE email = ?::citext", email);
    }

    public List<Member> findAll() throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM member ORDER BY full_name";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Member> members = new ArrayList<>();
            while (rs.next()) {
                members.add(map(rs));
            }
            return members;
        }
    }

    public boolean update(Member member) throws SQLException {
        Integer memberId = Objects.requireNonNull(member.id(),
                "member id: only a saved member can be updated");
        String sql = "UPDATE member SET full_name = ?, email = ?, phone = ?, is_active = ? "
                + "WHERE member_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, member.fullName());
            ps.setString(2, member.email());
            ps.setString(3, member.phone());
            ps.setBoolean(4, member.active());
            ps.setInt(5, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean deactivate(int memberId) throws SQLException {
        String sql = "UPDATE member SET is_active = false WHERE member_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    // The database refuses this once the member has any history; use deactivate() for them.
    public boolean delete(int memberId) throws SQLException {
        try (PreparedStatement ps =
                     connection.prepareStatement("DELETE FROM member WHERE member_id = ?")) {
            ps.setInt(1, memberId);
            return ps.executeUpdate() == 1;
        }
    }

    private Optional<Member> findOne(String sql, Object key) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private static Member map(ResultSet rs) throws SQLException {
        return new Member(
                rs.getInt("member_id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getObject("joined_on", LocalDate.class),
                rs.getBoolean("is_active"));
    }
}
