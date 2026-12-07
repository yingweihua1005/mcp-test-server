CREATE TABLE `order` (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 order_no VARCHAR(40) NOT NULL UNIQUE,
 placed_at DATETIME NOT NULL,
 order_status VARCHAR(30) NOT NULL,
 currency CHAR(3) NOT NULL DEFAULT 'CNY',
 freight_cents INT NOT NULL,
 total_cents INT NOT NULL,
 recipient VARCHAR(40) NOT NULL,
 masked_phone VARCHAR(30) NOT NULL,
 destination VARCHAR(150) NOT NULL,
 carrier VARCHAR(50) NOT NULL,
 tracking_no VARCHAR(60) NOT NULL,
 logistics_status VARCHAR(30) NOT NULL,
 estimated_delivery DATETIME NULL,
 signed_by VARCHAR(50) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE product (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 sku VARCHAR(60) NOT NULL UNIQUE,
 name VARCHAR(150) NOT NULL,
 specification VARCHAR(255) NOT NULL,
 price_cents INT NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
);
CREATE TABLE order_item (
 order_id BIGINT NOT NULL,
 product_id BIGINT NOT NULL,
 quantity INT NOT NULL,
 unit_price_cents INT NOT NULL,
 subtotal_cents INT NOT NULL,
 PRIMARY KEY (order_id,product_id),
 FOREIGN KEY (order_id) REFERENCES `order`(id),
 FOREIGN KEY (product_id) REFERENCES product(id)
);
CREATE TABLE order_logistics_event (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 order_id BIGINT NOT NULL,
 event_time DATETIME NOT NULL,
 location VARCHAR(150) NOT NULL,
 status VARCHAR(30) NOT NULL,
 description VARCHAR(255) NOT NULL,
 KEY idx_order_event (order_id,event_time),
 FOREIGN KEY (order_id) REFERENCES `order`(id)
);
