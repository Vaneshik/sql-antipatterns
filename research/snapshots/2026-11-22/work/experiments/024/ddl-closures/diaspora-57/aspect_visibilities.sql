CREATE TABLE `aspect_visibilities` (
  `id` int NOT NULL AUTO_INCREMENT,
  `shareable_id` int NOT NULL,
  `aspect_id` int NOT NULL,
  `shareable_type` varchar(255) COLLATE utf8mb4_bin NOT NULL DEFAULT 'Post',
  PRIMARY KEY (`id`),
  UNIQUE KEY `index_aspect_visibilities_on_shareable_and_aspect_id` (`shareable_id`,`shareable_type`(189),`aspect_id`),
  KEY `index_aspect_visibilities_on_aspect_id` (`aspect_id`),
  KEY `index_aspect_visibilities_on_shareable_id_and_shareable_type` (`shareable_id`,`shareable_type`(190)),
  CONSTRAINT `aspect_visibilities_aspect_id_fk` FOREIGN KEY (`aspect_id`) REFERENCES `aspects` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
