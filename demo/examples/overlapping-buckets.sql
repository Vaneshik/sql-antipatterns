SELECT COUNT(*) FILTER (
           WHERE paid_at BETWEEN '2024-01-01' AND '2024-02-01'
       ) AS january,
       COUNT(*) FILTER (
           WHERE paid_at BETWEEN '2024-02-01' AND '2024-03-01'
       ) AS february
FROM payment;
