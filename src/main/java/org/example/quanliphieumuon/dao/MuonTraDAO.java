package org.example.quanliphieumuon.dao;

import org.example.quanliphieumuon.model.MuonTraItem;
import org.example.quanliphieumuon.util.DatabaseConnection;

import java.sql.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public class MuonTraDAO {

    public List<String> getDanhSachDocGiaHoatDong() {
        List<String> list = new ArrayList<>();
        String sql = "SELECT ma_doc_gia, ten_doc_gia FROM DocGia WHERE trang_thai = 'Hoạt động'";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(rs.getString("ma_doc_gia") + " - " + rs.getString("ten_doc_gia"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public List<String> getDanhSachSach() {
        List<String> list = new ArrayList<>();
        String sql = "SELECT ma_sach, ten_sach, so_luong FROM Sach";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(rs.getString("ma_sach") + " - " + rs.getString("ten_sach")
                        + " (Còn: " + rs.getInt("so_luong") + ")");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public List<MuonTraItem> getDanhSachMuonTra(boolean chiXemQuaHan, String tuKhoa) {
        List<MuonTraItem> list = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
            SELECT pm.ma_phieu, dg.ma_doc_gia, dg.ten_doc_gia,
                   s.ma_sach, s.ten_sach, ct.so_luong,
                   pm.ngay_muon, pm.han_tra, ct.ngay_tra_thuc_te, pm.trang_thai
            FROM PhieuMuon pm
            JOIN DocGia dg ON pm.ma_doc_gia = dg.ma_doc_gia
            JOIN ChiTietPhieuMuon ct ON pm.ma_phieu = ct.ma_phieu
            JOIN Sach s ON ct.ma_sach = s.ma_sach
            WHERE 1=1
        """);

        if (chiXemQuaHan) {
            sql.append(" AND pm.trang_thai = 'Đang mượn' AND pm.han_tra < CURDATE()");
        }
        if (tuKhoa != null && !tuKhoa.trim().isEmpty()) {
            sql.append(" AND (dg.ten_doc_gia LIKE ? OR s.ten_sach LIKE ? OR CAST(pm.ma_phieu AS CHAR) LIKE ?)");
        }
        sql.append(" ORDER BY pm.ma_phieu DESC");

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {

            if (tuKhoa != null && !tuKhoa.trim().isEmpty()) {
                String pattern = "%" + tuKhoa.trim() + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }

            ResultSet rs = ps.executeQuery();
            LocalDate today = LocalDate.now();
            while (rs.next()) {
                LocalDate ngayMuon = rs.getDate("ngay_muon").toLocalDate();
                LocalDate hanTra = rs.getDate("han_tra").toLocalDate();
                Date traSql = rs.getDate("ngay_tra_thuc_te");
                LocalDate ngayTraThucTe = (traSql != null) ? traSql.toLocalDate() : null;
                String trangThai = rs.getString("trang_thai");

                long quaHan = 0;
                if ("Đang mượn".equals(trangThai) && today.isAfter(hanTra)) {
                    quaHan = ChronoUnit.DAYS.between(hanTra, today);
                } else if (ngayTraThucTe != null && ngayTraThucTe.isAfter(hanTra)) {
                    quaHan = ChronoUnit.DAYS.between(hanTra, ngayTraThucTe);
                }

                list.add(new MuonTraItem(
                        rs.getInt("ma_phieu"),
                        rs.getString("ma_doc_gia"),
                        rs.getString("ten_doc_gia"),
                        rs.getString("ma_sach"),
                        rs.getString("ten_sach"),
                        rs.getInt("so_luong"),
                        ngayMuon,
                        hanTra,
                        ngayTraThucTe,
                        trangThai,
                        quaHan
                ));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public String lapPhieuMuon(String maDocGia, String maSach, int soLuongMuon, LocalDate ngayMuon, LocalDate hanTra) {
        String checkStockSql = "SELECT so_luong FROM Sach WHERE ma_sach = ?";
        String insertPhieuSql = "INSERT INTO PhieuMuon (ma_doc_gia, ngay_muon, han_tra, trang_thai) VALUES (?, ?, ?, 'Đang mượn')";
        String insertChiTietSql = "INSERT INTO ChiTietPhieuMuon (ma_phieu, ma_sach, so_luong) VALUES (?, ?, ?)";
        String updateSachSql = "UPDATE Sach SET so_luong = so_luong - ? WHERE ma_sach = ?";

        Connection conn = null;
        try {
            conn = DatabaseConnection.getConnection();
            conn.setAutoCommit(false);

            try (PreparedStatement psCheck = conn.prepareStatement(checkStockSql)) {
                psCheck.setString(1, maSach);
                ResultSet rs = psCheck.executeQuery();
                if (!rs.next()) {
                    conn.rollback();
                    return "Không tìm thấy mã sách!";
                }
                int tonKho = rs.getInt("so_luong");
                if (tonKho < soLuongMuon) {
                    conn.rollback();
                    return "Số lượng sách trong kho không đủ (Hiện còn: " + tonKho + " cuốn)!";
                }
            }

            int maPhieuMoi = -1;
            try (PreparedStatement psPhieu = conn.prepareStatement(insertPhieuSql, Statement.RETURN_GENERATED_KEYS)) {
                psPhieu.setString(1, maDocGia);
                psPhieu.setDate(2, Date.valueOf(ngayMuon));
                psPhieu.setDate(3, Date.valueOf(hanTra));
                psPhieu.executeUpdate();
                ResultSet keys = psPhieu.getGeneratedKeys();
                if (keys.next()) {
                    maPhieuMoi = keys.getInt(1);
                }
            }

            try (PreparedStatement psChiTiet = conn.prepareStatement(insertChiTietSql)) {
                psChiTiet.setInt(1, maPhieuMoi);
                psChiTiet.setString(2, maSach);
                psChiTiet.setInt(3, soLuongMuon);
                psChiTiet.executeUpdate();
            }

            try (PreparedStatement psUpdate = conn.prepareStatement(updateSachSql)) {
                psUpdate.setInt(1, soLuongMuon);
                psUpdate.setString(2, maSach);
                psUpdate.executeUpdate();
            }

            conn.commit();
            return "OK";
        } catch (SQLException e) {
            if (conn != null) {
                try { conn.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            }
            e.printStackTrace();
            return "Lỗi CSDL: " + e.getMessage();
        } finally {
            if (conn != null) {
                try { conn.setAutoCommit(true); conn.close(); } catch (SQLException e) { e.printStackTrace(); }
            }
        }
    }

    public String traSach(int maPhieu, String maSach, int soLuongTra) {
        String updatePhieuSql = "UPDATE PhieuMuon SET trang_thai = 'Đã trả' WHERE ma_phieu = ?";
        String updateChiTietSql = "UPDATE ChiTietPhieuMuon SET ngay_tra_thuc_te = CURDATE() WHERE ma_phieu = ? AND ma_sach = ?";
        String updateSachSql = "UPDATE Sach SET so_luong = so_luong + ? WHERE ma_sach = ?";

        Connection conn = null;
        try {
            conn = DatabaseConnection.getConnection();
            conn.setAutoCommit(false);

            try (PreparedStatement ps1 = conn.prepareStatement(updatePhieuSql);
                 PreparedStatement ps2 = conn.prepareStatement(updateChiTietSql);
                 PreparedStatement ps3 = conn.prepareStatement(updateSachSql)) {

                ps1.setInt(1, maPhieu);
                ps1.executeUpdate();

                ps2.setInt(1, maPhieu);
                ps2.setString(2, maSach);
                ps2.executeUpdate();

                ps3.setInt(1, soLuongTra);
                ps3.setString(2, maSach);
                ps3.executeUpdate();
            }

            conn.commit();
            return "OK";
        } catch (SQLException e) {
            if (conn != null) {
                try { conn.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            }
            e.printStackTrace();
            return "Lỗi khi trả sách: " + e.getMessage();
        } finally {
            if (conn != null) {
                try { conn.setAutoCommit(true); conn.close(); } catch (SQLException e) { e.printStackTrace(); }
            }
        }
    }
}