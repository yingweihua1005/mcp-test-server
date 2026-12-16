"""Generate deterministic fictional order data for Flyway V2."""
from datetime import datetime, timedelta
from pathlib import Path

PRODUCTS = [
    ("NB-A14-512", "14 英寸轻薄笔记本", "16GB 内存 / 512GB 固态硬盘", 459900),
    ("MS-WL-02", "无线鼠标", "深灰色", 9900),
    ("PR-50-04", "A4 复印纸", "70g / 500 张 / 包", 2890),
    ("PN-BK-12", "中性笔套装", "黑色 / 12 支", 1980),
    ("HD-SSD-1T", "移动固态硬盘", "1TB / USB-C", 69900),
    ("CB-C-1M", "USB-C 数据线", "1 米", 3900),
    ("KB-MECH-01", "机械键盘", "87 键 / 青轴", 22900),
    ("MON-27-2K", "27 英寸显示器", "2K / 75Hz", 129900),
    ("HDSET-USB", "USB 通话耳机", "降噪麦克风", 15900),
    ("CAM-1080P", "视频会议摄像头", "1080P", 29900),
    ("BAG-15-BK", "电脑双肩包", "15 英寸 / 黑色", 16900),
    ("HUB-C-6IN1", "USB-C 扩展坞", "六接口", 19900),
    ("CHAIR-ERG", "人体工学椅", "可调腰托 / 黑色", 89900),
    ("LAMP-LED", "LED 护眼台灯", "三档色温", 12900),
    ("NOTE-A5", "A5 笔记本", "80 页 / 软面", 1200),
]

RECIPIENTS = [
    ("张先生", "138****2608", "湖南省长沙市岳麓区"),
    ("李女士", "139****4812", "广东省深圳市南山区"),
    ("王先生", "137****9025", "上海市浦东新区"),
    ("陈女士", "136****7134", "北京市朝阳区"),
    ("赵先生", "135****0861", "浙江省杭州市滨江区"),
]
CARRIERS = [("顺丰速运", "SF"), ("京东物流", "JD"), ("中通快递", "ZT")]
ORDER_COUNT = 100


def quoted(value):
    if value is None:
        return "NULL"
    if isinstance(value, int):
        return str(value)
    return "'" + str(value).replace("'", "''") + "'"


def insert(table, columns, values):
    names = ",".join("`" + name + "`" for name in columns)
    row = ",".join(map(quoted, values))
    return f"INSERT INTO `{table}` ({names}) VALUES ({row});"


def stamp(value):
    return value.strftime("%Y-%m-%d %H:%M:%S")


def order_rows(order_id):
    lines = []
    number = {1: "A100", 2: "B739", 3: "C846"}.get(order_id, f"ORD-202611-{order_id:04d}")
    status = "已签收" if order_id in (1, 3) or order_id % 4 == 0 else ["运输中", "派送中", "待发货"][order_id % 3]
    if order_id == 2:
        status = "运输中"
    day = {"已签收": 3, "运输中": 6, "派送中": 5, "待发货": 8}[status]
    placed = datetime(2026, 11, day, 8, 0) + timedelta(minutes=25 * (order_id % 20))
    recipient, phone, destination = RECIPIENTS[(order_id - 1) % len(RECIPIENTS)]
    carrier, prefix = CARRIERS[(order_id - 1) % len(CARRIERS)]
    product_ids = [((order_id * 3 + offset) % len(PRODUCTS)) + 1 for offset in range(1 + order_id % 3)]
    items = [(pid, 1 + (order_id + pid) % 3, PRODUCTS[pid - 1][3]) for pid in product_ids]
    freight = 0 if order_id % 3 == 0 else 1200
    total = sum(quantity * price for _, quantity, price in items) + freight
    tracking = f"{prefix}202611{order_id:06d}"
    estimated = placed + timedelta(days=3)
    signed_by = ("本人签收" if order_id % 2 else "前台代收") if status == "已签收" else None
    lines.append(insert("order", ["id", "order_no", "placed_at", "order_status", "currency", "freight_cents", "total_cents", "recipient", "masked_phone", "destination", "carrier", "tracking_no", "logistics_status", "estimated_delivery", "signed_by"],
                        [order_id, number, stamp(placed), status, "CNY", freight, total, recipient, phone, destination, carrier, tracking, status, stamp(estimated), signed_by]))
    for pid, quantity, price in items:
        lines.append(insert("order_item", ["order_id", "product_id", "quantity", "unit_price_cents", "subtotal_cents"], [order_id, pid, quantity, price, quantity * price]))
    events = [(placed + timedelta(hours=2), "商家仓库", "已下单", "订单已确认，等待仓库处理")]
    if status != "待发货":
        events.append((placed + timedelta(hours=7), destination, "已揽收", "包裹已由快递员揽收"))
        events.append((placed + timedelta(days=1), destination, "运输中", "包裹已到达目的地转运中心"))
    if status in ("派送中", "已签收"):
        events.append((placed + timedelta(days=2, hours=1), destination, "派送中", "快递员正在派送"))
    if status == "已签收":
        events.append((placed + timedelta(days=2, hours=5), destination, "已签收", signed_by))
    for time, location, event_status, description in events:
        lines.append(insert("order_logistics_event", ["order_id", "event_time", "location", "status", "description"], [order_id, stamp(time), location, event_status, description]))
    return lines


def main():
    lines = ["-- Fixed, fictional data. Regenerate with test-support/generate_seed.py."]
    for product_id, (sku, name, specification, price) in enumerate(PRODUCTS, 1):
        lines.append(insert("product", ["id", "sku", "name", "specification", "price_cents"], [product_id, sku, name, specification, price]))

    for order_id in range(1, ORDER_COUNT + 1):
        lines.extend(order_rows(order_id))

    target = Path(__file__).resolve().parents[1] / "src/main/resources/db/migration/V2__sample_orders.sql"
    target.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"generated {target.name}: {ORDER_COUNT} orders, {len(PRODUCTS)} products")


if __name__ == "__main__":
    main()
