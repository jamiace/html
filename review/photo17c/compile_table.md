# photo17c 讀取時著色器編譯對照（測試版 23021ca3，單次觀察）

讀取期間＝開頁到第一張截圖之前。rAF 欄位是我在測試頁加的 requestAnimationFrame 計時（>150 ms 的幀）。執行順序：A → B 白天 → B 夜間 → A 第二次。

| 執行 | 最慢 getProgramInfoLog | >150 ms 幀數 | 最長幀 | >150 ms 幀合計 | 第一張截圖時間 |
|---|---|---|---|---|---|
| 1. A index_a.html（無 z17 航照）白天，第一次 | 3379.3 ms | 17 | 3483 ms | 13071 ms | 33.7 s |
| 2. B index.html（新串流）白天 | 60.2 ms | 17 | 1967 ms | 10268 ms | 31.6 s |
| 3. B index.html 夜間 | 61.7 ms | 17 | 1958 ms | 10672 ms | 26.7 s |
| 4. A index_a.html 白天，第二次（加跑，在 B 之後） | 56.6 ms | 17 | 2042 ms | 10164 ms | 26.0 s |
