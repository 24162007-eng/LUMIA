# BẢNG KẾT QUẢ KIỂM THỬ MÔ HÌNH AI & HIỆU NĂNG - LUMIA (MODULE SEE & ALERT)

**Người thực hiện kiểm thử**: Tân (Module SEE & ALERT)  
**Thời gian kiểm thử**: Tuần 4 (Hạn 30/11)  
**Thiết bị kiểm thử**: Điện thoại Android thật (CameraX + ML Kit)  

---

## 📊 Bảng số liệu kiểm thử thực tế

| STT | Môi trường test (Phòng học / Hành lang / Thiếu sáng / Ngược sáng) | Đối tượng / Văn bản test | Kết quả nhận diện | Độ tin cậy (%) | Thời gian phản hồi (ms) | Đánh giá (Đạt / Chưa đạt) | Ghi chú |
|:---:|:---|:---|:---|:---:|:---:|:---:|:---|
| 1 | Phòng học (Đủ sáng) | Bàn học, Ghế | Bàn học | 92% | 120 ms | Đạt | Nhận diện chính xác, đọc giọng TTS mượt |
| 2 | Phòng học (Đủ sáng) | Văn bản trên bảng / Giấy | "LUMIA Assistant" | 88% | 145 ms | Đạt | Đọc OCR chính xác |
| 3 | Hành lang (Ánh sáng tự nhiên) | Người đi lại, Cột nhà | Người | 90% | 110 ms | Đạt | Cảnh báo vị trí Giữa/Trái đúng |
| 4 | Hành lang (Bóng râm) | Xe đạp, Thùng rác | Xe đạp | 85% | 135 ms | Đạt | Phản hồi nhanh |
| 5 | Thiếu sáng (Phòng tối / Chiều tối) | Bàn, Cửa ra vào | Bàn | 72% | 180 ms | Đạt | Độ trễ tăng nhẹ do ánh sáng yếu |
| 6 | Ngược sáng (Gần cửa sổ) | Ghế, Người | Ghế | 78% | 165 ms | Đạt | Vẫn giữ được độ tin cậy > 70% |
| 7 | Thiếu sáng | Văn bản in nhỏ | "LUMIA" | 65% | 210 ms | Đạt | Cần giữ máy yên tĩnh |
| 8 | Phòng học (Di chuyển nhanh) | Vật cản phía trước | Xe đạp | 89% | 95 ms | Đạt | Ngắt câu đọc cũ và cảnh báo tức thì kèm rung |

---

## ⚡ Tóm tắt chỉ số hiệu năng (Benchmark Target)
- **Độ trễ trung bình (Inference Latency)**: ~100 - 150 ms / frame
- **Tần suất phân tích**: 500 ms / lần (ImageAnalysis Keep Only Latest)
- **Độ tin cậy trung bình (Confidence)**: >= 75%
- **Logcat Benchmark Tag**: `LUMIA_BENCHMARK`
