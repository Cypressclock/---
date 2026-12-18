import fs from "node:fs";
import path from "node:path";

const [, , sourcePath, outputPath] = process.argv;

if (!sourcePath || !outputPath) {
  console.error("Usage: node tools/render_er.mjs <source.mmd> <output.svg>");
  process.exit(1);
}

const source = fs.readFileSync(sourcePath, "utf8");
const entities = new Map();
const lines = source.split(/\r?\n/);

for (let index = 0; index < lines.length; index += 1) {
  const entityMatch = lines[index].match(/^\s{4}([A-Z][A-Z0-9_]*)\s*\{$/);
  if (!entityMatch) {
    continue;
  }

  const name = entityMatch[1];
  const attributes = [];
  index += 1;
  while (index < lines.length && !lines[index].includes("}")) {
    const attribute = lines[index].trim();
    if (attribute) {
      attributes.push(attribute);
    }
    index += 1;
  }
  entities.set(name, attributes);
}

const relationships = [];
for (const line of lines) {
  const relationMatch = line.match(
    /^\s{4}([A-Z][A-Z0-9_]*)\s+([|o}{]{2}--[|o}{]{2})\s+([A-Z][A-Z0-9_]*)\s*:\s*(.+)$/
  );
  if (relationMatch) {
    relationships.push({
      left: relationMatch[1],
      cardinality: relationMatch[2],
      right: relationMatch[3],
      label: relationMatch[4].replaceAll("_", " "),
    });
  }
}

const positions = {
  CREDIT_POLICY: [60, 112],
  CUSTOMER: [410, 112],
  CUSTOMER_ADDRESS: [410, 245],
  SALES_ORDER: [760, 80],
  SALES_ORDER_ITEM: [760, 245],
  INVENTORY_RESERVATION: [760, 410],
  PAYMENT: [760, 575],
  ACCOUNT_TRANSACTION: [760, 740],
  SHIPMENT: [760, 905],
  SHIPMENT_ITEM: [760, 1070],

  PUBLISHER: [60, 330],
  BOOK_SERIES: [60, 470],
  BOOK: [60, 610],
  AUTHOR: [60, 765],
  BOOK_AUTHOR: [410, 610],
  KEYWORD: [60, 920],
  BOOK_KEYWORD: [410, 920],

  SUPPLIER: [1110, 112],
  BOOK_SUPPLIER: [1110, 245],
  INVENTORY_LOCATION: [1110, 410],
  INVENTORY: [1110, 575],
  INVENTORY_MOVEMENT: [1110, 740],
  SHORTAGE_REQUEST: [1110, 905],
  PURCHASE_ORDER: [1460, 410],
  PURCHASE_ORDER_ITEM: [1460, 575],
  STAFF_USER: [1110, 1070],
  APP_SESSION: [410, 1070],
  REFUND: [60, 1070],
  PURCHASE_RECEIPT: [1460, 740],
  STAFF_ADMIN_AUDIT: [1460, 905],
  CUSTOMER_ADMIN_AUDIT: [1460, 1070],
};

const missing = [...entities.keys()].filter((name) => !positions[name]);
if (missing.length > 0) {
  throw new Error(`Missing layout positions: ${missing.join(", ")}`);
}

const cardWidth = 240;
const cardHeight = 126;
const width = 1760;
const height = 1300;

function escapeXml(value) {
  return value
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

function edgePoint(from, to) {
  const [fromX, fromY] = from;
  const [toX, toY] = to;
  const dx = toX - fromX;
  const dy = toY - fromY;
  const halfWidth = cardWidth / 2;
  const halfHeight = cardHeight / 2;
  const scaleX = dx === 0 ? Number.POSITIVE_INFINITY : halfWidth / Math.abs(dx);
  const scaleY = dy === 0 ? Number.POSITIVE_INFINITY : halfHeight / Math.abs(dy);
  const scale = Math.min(scaleX, scaleY);
  return [fromX + dx * scale, fromY + dy * scale];
}

function center([x, y]) {
  return [x + cardWidth / 2, y + cardHeight / 2];
}

function cardinalityLabel(symbol) {
  const optional = symbol.startsWith("o") ? "0.." : "";
  return `${optional}${symbol.endsWith("{") ? "N" : "1"}`;
}

const relationSvg = relationships
  .map((relation, relationIndex) => {
    if (!positions[relation.left] || !positions[relation.right]) {
      return "";
    }
    const leftCenter = center(positions[relation.left]);
    const rightCenter = center(positions[relation.right]);
    const [x1, y1] = edgePoint(leftCenter, rightCenter);
    const [x2, y2] = edgePoint(rightCenter, leftCenter);
    const middleX = (x1 + x2) / 2;
    const middleY = (y1 + y2) / 2;
    const bend = relationIndex % 2 === 0 ? -18 : 18;
    const controlX = middleX;
    const controlY = middleY + bend;
    const length = Math.hypot(x2 - x1, y2 - y1) || 1;
    const unitX = (x2 - x1) / length;
    const unitY = (y2 - y1) / length;
    const [leftCardinality, rightCardinality] = relation.cardinality.split("--");
    return `
      <g class="relation">
        <title>${escapeXml(relation.left)} ${escapeXml(relation.cardinality)} ${escapeXml(
          relation.right
        )} : ${escapeXml(relation.label)}</title>
        <path d="M ${x1.toFixed(1)} ${y1.toFixed(1)} Q ${controlX.toFixed(1)} ${controlY.toFixed(
          1
        )} ${x2.toFixed(1)} ${y2.toFixed(1)}" />
        <circle cx="${x1.toFixed(1)}" cy="${y1.toFixed(1)}" r="3.5" />
        <circle cx="${x2.toFixed(1)}" cy="${y2.toFixed(1)}" r="3.5" />
        <text class="cardinality" x="${(x1 + unitX * 27).toFixed(1)}" y="${(
          y1 +
          unitY * 27 -
          6
        ).toFixed(1)}" text-anchor="middle">${cardinalityLabel(leftCardinality)}</text>
        <text class="cardinality" x="${(x2 - unitX * 27).toFixed(1)}" y="${(
          y2 -
          unitY * 27 -
          6
        ).toFixed(1)}" text-anchor="middle">${cardinalityLabel(rightCardinality)}</text>
      </g>`;
  })
  .join("");

const entitySvg = [...entities.entries()]
  .map(([name, attributes]) => {
    const [x, y] = positions[name];
    const shown = attributes.slice(0, 5);
    const fields = shown
      .map((attribute, attributeIndex) => {
        const yPosition = y + 49 + attributeIndex * 15;
        return `<text class="attribute" x="${x + 13}" y="${yPosition}">${escapeXml(
          attribute
        )}</text>`;
      })
      .join("");
    const more =
      attributes.length > shown.length
        ? `<text class="more" x="${x + cardWidth - 13}" y="${
            y + cardHeight - 10
          }" text-anchor="end">+${attributes.length - shown.length} fields</text>`
        : "";
    return `
      <g class="entity">
        <title>${escapeXml(name)}</title>
        <rect class="card" x="${x}" y="${y}" width="${cardWidth}" height="${cardHeight}" rx="9" />
        <rect class="title-band" x="${x}" y="${y}" width="${cardWidth}" height="31" rx="9" />
        <rect class="title-fill" x="${x}" y="${y + 22}" width="${cardWidth}" height="9" />
        <text class="entity-title" x="${x + 13}" y="${y + 21}">${escapeXml(name)}</text>
        ${fields}
        ${more}
      </g>`;
  })
  .join("");

const legend = `
  <g class="legend">
    <text x="60" y="1235" class="legend-title">领域</text>
    <rect x="125" y="1218" width="14" height="14" fill="#dbeafe" stroke="#2563eb" />
    <text x="146" y="1230" class="legend-text">客户与销售</text>
    <rect x="260" y="1218" width="14" height="14" fill="#dcfce7" stroke="#16a34a" />
    <text x="281" y="1230" class="legend-text">图书目录</text>
    <rect x="390" y="1218" width="14" height="14" fill="#fef3c7" stroke="#d97706" />
    <text x="411" y="1230" class="legend-text">采购、库存与发货</text>
    <text x="60" y="1260" class="legend-text">说明：实体主键/外键及完整字段以 data-dictionary.md 为准；关系语义见 er-diagram.mmd。</text>
  </g>`;

const svg = `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">
  <defs>
    <style>
      .background { fill: #f8fafc; }
      .group-customer { fill: #eff6ff; stroke: #bfdbfe; }
      .group-catalog { fill: #f0fdf4; stroke: #bbf7d0; }
      .group-ops { fill: #fffbeb; stroke: #fde68a; }
      .relation path { fill: none; stroke: #64748b; stroke-width: 1.4; opacity: 0.72; }
      .relation circle { fill: #64748b; }
      .relation .cardinality { fill: #334155; font: 700 10px "Segoe UI", "Microsoft YaHei", sans-serif; paint-order: stroke; stroke: #f8fafc; stroke-width: 3px; stroke-linejoin: round; }
      .entity .card { fill: #ffffff; stroke: #334155; stroke-width: 1.4; filter: drop-shadow(0 2px 2px rgba(15, 23, 42, .10)); }
      .title-band { fill: #1e3a5f; stroke: none; }
      .title-fill { fill: #1e3a5f; stroke: none; }
      .entity-title { fill: #ffffff; font: 700 13px "Segoe UI", "Microsoft YaHei", sans-serif; letter-spacing: .2px; }
      .attribute { fill: #334155; font: 11px "Cascadia Mono", "Consolas", monospace; }
      .more { fill: #64748b; font: 10px "Segoe UI", "Microsoft YaHei", sans-serif; }
      .page-title { fill: #0f172a; font: 700 28px "Microsoft YaHei", "Segoe UI", sans-serif; }
      .page-subtitle { fill: #475569; font: 14px "Microsoft YaHei", "Segoe UI", sans-serif; }
      .group-title { fill: #334155; font: 700 15px "Microsoft YaHei", "Segoe UI", sans-serif; }
      .legend-title { fill: #0f172a; font: 700 13px "Microsoft YaHei", "Segoe UI", sans-serif; }
      .legend-text { fill: #475569; font: 12px "Microsoft YaHei", "Segoe UI", sans-serif; }
    </style>
  </defs>

  <rect class="background" width="${width}" height="${height}" />
  <text class="page-title" x="60" y="35">网上书店管理系统 E-R 图</text>
  <text class="page-subtitle" x="60" y="58">数据库实体关系版 · MySQL 8 · 文档版本 0.1</text>

  <rect class="group-customer" x="35" y="62" width="1000" height="1148" rx="16" />
  <rect class="group-catalog" x="35" y="276" width="640" height="800" rx="16" />
  <rect class="group-ops" x="1085" y="62" width="640" height="1148" rx="16" />
  <text class="group-title" x="55" y="97">客户、订单、付款与发货</text>
  <text class="group-title" x="55" y="311">图书目录</text>
  <text class="group-title" x="1105" y="97">供应商、库存与采购</text>

  ${relationSvg}
  ${entitySvg}
  ${legend}
</svg>
`;

fs.mkdirSync(path.dirname(outputPath), { recursive: true });
fs.writeFileSync(outputPath, svg, "utf8");
console.log(
  `Rendered ${entities.size} entities and ${relationships.length} relationships to ${outputPath}`
);
