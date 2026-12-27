-- Initial schema. Apply only through an explicit migration step.

CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `email` varchar(255) NOT NULL,
  `name` varchar(255) NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK6dotkott2kjsp8vw4d0m25fb7` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `accounts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `archived` bit(1) NOT NULL,
  `balance` decimal(19,2) NOT NULL,
  `name` varchar(255) NOT NULL,
  `type` enum('BANK','CASH','CREDIT_CARD','OTHER','WALLET') NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKnjuop33mo69pd79ctplkck40n` (`user_id`),
  CONSTRAINT `FKnjuop33mo69pd79ctplkck40n` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `categories` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `archived` bit(1) NOT NULL,
  `name` varchar(100) NOT NULL,
  `type` enum('EXPENSE','INCOME','TRANSFER') NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKghuylkwuedgl2qahxjt8g41kb` (`user_id`),
  CONSTRAINT `FKghuylkwuedgl2qahxjt8g41kb` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `expense_groups` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `archived` bit(1) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `name` varchar(120) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `owner_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKmq528diu47r4d5gwix03u3bsi` (`owner_id`),
  CONSTRAINT `FKmq528diu47r4d5gwix03u3bsi` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `friends` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `archived` bit(1) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `email` varchar(254) DEFAULT NULL,
  `name` varchar(120) NOT NULL,
  `phone` varchar(20) DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  `owner_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK2be5o9r8t3c66kcis55pa8deg` (`owner_id`),
  CONSTRAINT `FK2be5o9r8t3c66kcis55pa8deg` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `expense_group_members` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `active` bit(1) NOT NULL,
  `joined_at` datetime(6) NOT NULL,
  `group_id` bigint NOT NULL,
  `friend_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_expense_group_friend` (`group_id`,`friend_id`),
  KEY `FKglryspo7fjevtilchxy0yqf71` (`friend_id`),
  CONSTRAINT `FKek3xmgm2tiyi9fd5ilm2o0m7f` FOREIGN KEY (`group_id`) REFERENCES `expense_groups` (`id`),
  CONSTRAINT `FKglryspo7fjevtilchxy0yqf71` FOREIGN KEY (`friend_id`) REFERENCES `friends` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `transactions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `description` varchar(255) DEFAULT NULL,
  `type` enum('EXPENSE','INCOME','TRANSFER') NOT NULL,
  `category_id` bigint DEFAULT NULL,
  `destination_account_id` bigint DEFAULT NULL,
  `source_account_id` bigint DEFAULT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKsqqi7sneo04kast0o138h19mv` (`category_id`),
  KEY `FK5598b948ilps8u4o3qvfo4j52` (`destination_account_id`),
  KEY `FKr5dnv4t6f45ltol1wu5u27cqu` (`source_account_id`),
  KEY `FKqwv7rmvc8va8rep7piikrojds` (`user_id`),
  CONSTRAINT `FK5598b948ilps8u4o3qvfo4j52` FOREIGN KEY (`destination_account_id`) REFERENCES `accounts` (`id`),
  CONSTRAINT `FKqwv7rmvc8va8rep7piikrojds` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKr5dnv4t6f45ltol1wu5u27cqu` FOREIGN KEY (`source_account_id`) REFERENCES `accounts` (`id`),
  CONSTRAINT `FKsqqi7sneo04kast0o138h19mv` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `refunds` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `reason` varchar(255) DEFAULT NULL,
  `account_id` bigint NOT NULL,
  `original_transaction_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKedxakl0o83vlpk1jrkoe7yu5e` (`account_id`),
  KEY `FKjtd1gdmugbm32eacmfw614fk2` (`original_transaction_id`),
  KEY `FKrtxief4co3k1lfklj7n05m8mo` (`user_id`),
  CONSTRAINT `FKedxakl0o83vlpk1jrkoe7yu5e` FOREIGN KEY (`account_id`) REFERENCES `accounts` (`id`),
  CONSTRAINT `FKjtd1gdmugbm32eacmfw614fk2` FOREIGN KEY (`original_transaction_id`) REFERENCES `transactions` (`id`),
  CONSTRAINT `FKrtxief4co3k1lfklj7n05m8mo` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `shared_expenses` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `spent_at` datetime(6) NOT NULL,
  `title` varchar(120) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `voided` bit(1) NOT NULL,
  `group_id` bigint NOT NULL,
  `owner_id` bigint NOT NULL,
  `paid_by_friend_id` bigint DEFAULT NULL,
  `source_transaction_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK7oj3vu0ntpger25scu0ykrof5` (`source_transaction_id`),
  KEY `idx_shared_expense_group` (`group_id`),
  KEY `idx_shared_expense_owner` (`owner_id`),
  KEY `FKsay6a6ceo13i37eqrx745jcr7` (`paid_by_friend_id`),
  CONSTRAINT `FKifu3oq91i4koentoidbwy77df` FOREIGN KEY (`source_transaction_id`) REFERENCES `transactions` (`id`),
  CONSTRAINT `FKld2w2ybfe4fy79e3t8ec4pm41` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKsay6a6ceo13i37eqrx745jcr7` FOREIGN KEY (`paid_by_friend_id`) REFERENCES `friends` (`id`),
  CONSTRAINT `FKth8is41b8dtiti3vefp4w7fra` FOREIGN KEY (`group_id`) REFERENCES `expense_groups` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `shared_expense_splits` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `participant_key` varchar(64) NOT NULL,
  `friend_id` bigint DEFAULT NULL,
  `shared_expense_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_expense_participant` (`shared_expense_id`,`participant_key`),
  KEY `FK8dlt8eriwxqdmjkoj69ysc56o` (`friend_id`),
  CONSTRAINT `FK303brngsjwu2eg3e8kckurjbx` FOREIGN KEY (`shared_expense_id`) REFERENCES `shared_expenses` (`id`),
  CONSTRAINT `FK8dlt8eriwxqdmjkoj69ysc56o` FOREIGN KEY (`friend_id`) REFERENCES `friends` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `group_settlements` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `client_request_id` varchar(36) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `note` varchar(255) DEFAULT NULL,
  `settled_at` datetime(6) NOT NULL,
  `voided` bit(1) NOT NULL,
  `group_id` bigint NOT NULL,
  `from_friend_id` bigint DEFAULT NULL,
  `owner_id` bigint NOT NULL,
  `to_friend_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_group_settlement_request` (`group_id`,`client_request_id`),
  KEY `idx_settlement_group` (`group_id`),
  KEY `idx_settlement_owner` (`owner_id`),
  KEY `FK1ui0g0an1acsf8x2wdtmfmhxy` (`from_friend_id`),
  KEY `FKerevxyldmxpl47vek7f6w3nd2` (`to_friend_id`),
  CONSTRAINT `FK1ui0g0an1acsf8x2wdtmfmhxy` FOREIGN KEY (`from_friend_id`) REFERENCES `friends` (`id`),
  CONSTRAINT `FKd7u87fkh34pot4l1qhiab9nx1` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKerevxyldmxpl47vek7f6w3nd2` FOREIGN KEY (`to_friend_id`) REFERENCES `friends` (`id`),
  CONSTRAINT `FKhorj9yjrqm6e91wn320hfa7je` FOREIGN KEY (`group_id`) REFERENCES `expense_groups` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `upi_captures` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `amount` decimal(19,2) NOT NULL,
  `client_event_id` varchar(36) NOT NULL,
  `counterparty` varchar(120) DEFAULT NULL,
  `direction` enum('CREDIT','DEBIT','UNKNOWN') NOT NULL,
  `occurred_at` datetime(6) NOT NULL,
  `possible_duplicate_of_capture_id` bigint DEFAULT NULL,
  `received_at` datetime(6) NOT NULL,
  `reference_id` varchar(80) DEFAULT NULL,
  `reviewed_at` datetime(6) DEFAULT NULL,
  `source_package` varchar(180) NOT NULL,
  `status` enum('CONFIRMED','DISMISSED','PENDING_REVIEW','POSSIBLE_DUPLICATE') NOT NULL,
  `linked_transaction_id` bigint DEFAULT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_upi_captures_user_event` (`user_id`,`client_event_id`),
  UNIQUE KEY `UKsuvtoh8s767mgkkj420s5tpu2` (`linked_transaction_id`),
  KEY `idx_upi_captures_user_status_received` (`user_id`,`status`,`received_at`),
  KEY `idx_upi_captures_user_reference` (`user_id`,`reference_id`),
  CONSTRAINT `FKkar9rqd70ruom368r0su6m51u` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKq2djdbtnvgtp9q41jw83h3uis` FOREIGN KEY (`linked_transaction_id`) REFERENCES `transactions` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `budgets` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `limit_amount` decimal(19,2) NOT NULL,
  `budget_month` int NOT NULL,
  `budget_year` int NOT NULL,
  `category_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKoslag43xu882hugyrnwu4xeeq` (`user_id`,`category_id`,`budget_year`,`budget_month`),
  KEY `FKn7qib00712y8dwelmqfwis6ka` (`category_id`),
  CONSTRAINT `FKln0tm5tgf3f9q3sp9sa5m8m7b` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKn7qib00712y8dwelmqfwis6ka` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
