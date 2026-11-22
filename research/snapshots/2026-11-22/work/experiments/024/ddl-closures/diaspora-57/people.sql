CREATE TABLE `people` (
  `id` int NOT NULL AUTO_INCREMENT,
  `guid` varchar(255) COLLATE utf8mb4_bin NOT NULL,
  `diaspora_handle` varchar(255) COLLATE utf8mb4_bin NOT NULL,
  `serialized_public_key` text COLLATE utf8mb4_bin NOT NULL,
  `owner_id` int DEFAULT NULL,
  `created_at` datetime NOT NULL,
  `updated_at` datetime NOT NULL,
  `closed_account` tinyint(1) DEFAULT '0',
  `fetch_status` int DEFAULT '0',
  `pod_id` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `index_people_on_diaspora_handle` (`diaspora_handle`(191)),
  UNIQUE KEY `index_people_on_guid` (`guid`(191)),
  UNIQUE KEY `index_people_on_owner_id` (`owner_id`),
  KEY `people_pod_id_fk` (`pod_id`),
  CONSTRAINT `people_pod_id_fk` FOREIGN KEY (`pod_id`) REFERENCES `pods` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
