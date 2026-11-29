-- SQL script to create a db and table for storing vector embeddings in MariaDB
drop database if exists vectordb;
create database vectordb;
use vectordb;
DROP TABLE IF EXISTS vector_store;
CREATE TABLE vector_store (
  id CHAR(36) NOT NULL DEFAULT (UUID()),
  content TEXT DEFAULT NULL,
  metadata LONGTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin DEFAULT NULL CHECK (json_valid(metadata)),
  embedding VECTOR(1024) NOT NULL,
  PRIMARY KEY (id),
  VECTOR INDEX vector_store_embedding_idx (embedding)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;