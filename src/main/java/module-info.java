module org.example.quanliphieumuon {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;

    opens org.example.quanliphieumuon to javafx.fxml;
    opens org.example.quanliphieumuon.controller to javafx.fxml;
    opens org.example.quanliphieumuon.model to javafx.base;

    exports org.example.quanliphieumuon;
}