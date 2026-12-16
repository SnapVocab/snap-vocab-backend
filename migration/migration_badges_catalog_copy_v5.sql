-- Refresh shipped catalog descriptions only. Admin-authored copy stays intact.
START TRANSACTION;
UPDATE badges
SET description = CONCAT('Duy trì chuỗi ', threshold, ' ngày học. Làm quiz, ôn thẻ hoặc lưu từ đã quét để ghi nhận ngày học.'), updated_at = NOW(6)
WHERE code IN ('STREAK_7', 'STREAK_30', 'STREAK_100')
  AND description IN (
    CONCAT('Hoàn thành ít nhất 1 quiz mỗi ngày, ', threshold, ' ngày liên tiếp'),
    CONCAT('Làm quiz hoặc ôn thẻ mỗi ngày, ', threshold, ' ngày liên tiếp'),
    CONCAT('Làm quiz hoặc ôn thẻ ', threshold, ' ngày trong một chuỗi không đứt'),
    CONCAT('Học (quiz, ôn thẻ hoặc lưu từ đã quét) ', threshold, ' ngày trong một chuỗi không đứt')
  );
UPDATE badges
SET description = CONCAT('Tự thêm ', threshold, ' từ khác nhau có đủ từ và bản dịch vào bộ sưu tập của bạn.'), updated_at = NOW(6)
WHERE code IN ('WORDS_10', 'WORDS_100', 'WORDS_500')
  AND description = CONCAT('Tự thêm ', threshold, ' từ khác nhau vào bộ sưu tập của bạn');
COMMIT;
