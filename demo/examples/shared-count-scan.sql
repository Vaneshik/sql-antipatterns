SELECT
  (SELECT COUNT(*) FROM payment
   WHERE paid_at >= '2024-01-01' AND paid_at < '2024-02-01') AS january,
  (SELECT COUNT(*) FROM payment
   WHERE paid_at >= '2024-02-01' AND paid_at < '2024-03-01') AS february;
