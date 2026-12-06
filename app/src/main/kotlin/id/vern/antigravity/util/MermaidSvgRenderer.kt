package id.vern.antigravity.util

/**
 * Provides a self-contained offline SVG diagram renderer script for Mermaid
 * flowcharts, graph TD/LR, sequence diagrams, state diagrams, and pie charts
 * without requiring internet access.
 */
object MermaidSvgRenderer {

    fun inlineScriptTag(isDark: Boolean): String {
        val nodeBg = if (isDark) "#161B22" else "#FFFFFF"
        val nodeStroke = if (isDark) "#38BDF8" else "#2979FF"
        val edgeStroke = if (isDark) "#8B949E" else "#57606A"
        val textColor = if (isDark) "#E6EDF3" else "#1F2328"
        val labelBg = if (isDark) "#0D1117" else "#F6F8FA"
        val accent = if (isDark) "#10B981" else "#0969DA"

        return """
<script>
window.__renderMermaidOffline = function(code, container) {
  try {
    var src = (code || '').trim();
    if (!src) return false;
    var lines = src.split(/\r?\n/).map(function(l) { return l.trim(); }).filter(function(l) {
      return l && l.indexOf('%%') !== 0;
    });
    if (!lines.length) return false;
    var header = lines[0].toLowerCase();
    var ns = 'http://www.w3.org/2000/svg';
    function el(tag, attrs, txt) {
      var n = document.createElementNS(ns, tag);
      if (attrs) Object.keys(attrs).forEach(function(k) { n.setAttribute(k, String(attrs[k])); });
      if (txt !== undefined) n.textContent = txt;
      return n;
    }

    if (header.indexOf('sequencediagram') === 0) {
      var participants = [];
      var pMap = {};
      function addP(id, label) {
        if (!pMap[id]) {
          pMap[id] = { id: id, label: label || id, idx: participants.length };
          participants.push(pMap[id]);
        }
      }
      var msgs = [];
      for (var i = 1; i < lines.length; i++) {
        var ln = lines[i];
        var pm = ln.match(/^participant\s+(\S+)(?:\s+as\s+(.+))?$/i);
        if (pm) { addP(pm[1], pm[2] || pm[1]); continue; }
        var mm = ln.match(/^(\S+?)\s*(--?>>?|--?>|->)\s*(\S+?)\s*:\s*(.*)$/);
        if (mm) {
          addP(mm[1], mm[1]);
          addP(mm[3], mm[3]);
          msgs.push({ from: mm[1], arrow: mm[2], to: mm[3], text: mm[4] || '' });
        }
      }
      if (!participants.length) return false;
      var colW = Math.max(120, Math.min(180, Math.floor(540 / participants.length)));
      var w = Math.max(320, participants.length * colW + 40);
      var h = 90 + msgs.length * 46;
      var svg = el('svg', { viewBox: '0 0 ' + w + ' ' + h, style: 'width:100%;height:auto;max-width:100%;display:block;' });
      var defs = el('defs');
      var mk = el('marker', { id: 'm-arr', markerWidth: '8', markerHeight: '8', refX: '7', refY: '4', orient: 'auto' });
      mk.appendChild(el('path', { d: 'M0,1 L8,4 L0,7 z', fill: '$edgeStroke' }));
      defs.appendChild(mk);
      svg.appendChild(defs);
      participants.forEach(function(p) {
        var cx = 20 + p.idx * colW + colW / 2;
        svg.appendChild(el('rect', { x: cx - 48, y: 10, width: 96, height: 28, rx: 6, fill: '$nodeBg', stroke: '$nodeStroke', 'stroke-width': 1.5 }));
        svg.appendChild(el('text', { x: cx, y: 28, 'text-anchor': 'middle', fill: '$textColor', 'font-size': 11, 'font-weight': '600' }, p.label.slice(0, 14)));
        svg.appendChild(el('line', { x1: cx, y1: 38, x2: cx, y2: h - 16, stroke: '$edgeStroke', 'stroke-dasharray': '4,3', 'stroke-width': 1 }));
      });
      msgs.forEach(function(m, idx) {
        var y = 64 + idx * 44;
        var x1 = 20 + pMap[m.from].idx * colW + colW / 2;
        var x2 = 20 + pMap[m.to].idx * colW + colW / 2;
        var dashed = m.arrow.indexOf('--') === 0 ? '5,3' : '';
        if (x1 === x2) {
          svg.appendChild(el('path', { d: 'M' + x1 + ',' + (y - 6) + ' C' + (x1 + 42) + ',' + (y - 6) + ' ' + (x1 + 42) + ',' + (y + 16) + ' ' + x1 + ',' + (y + 16), fill: 'none', stroke: '$edgeStroke', 'stroke-width': 1.5, 'marker-end': 'url(#m-arr)' }));
          svg.appendChild(el('text', { x: x1 + 46, y: y + 7, fill: '$textColor', 'font-size': 10 }, m.text.slice(0, 26)));
        } else {
          svg.appendChild(el('line', { x1: x1, y1: y, x2: x2, y2: y, stroke: '$edgeStroke', 'stroke-width': 1.5, 'stroke-dasharray': dashed, 'marker-end': 'url(#m-arr)' }));
          svg.appendChild(el('text', { x: (x1 + x2) / 2, y: y - 5, 'text-anchor': 'middle', fill: '$textColor', 'font-size': 10 }, m.text.slice(0, 28)));
        }
      });
      container.innerHTML = '';
      container.appendChild(svg);
      return true;
    }

    if (header.indexOf('graph') === 0 || header.indexOf('flowchart') === 0 || header.indexOf('statediagram') === 0) {
      var isLR = /\s(lr|rl)\b/.test(header);
      var nodes = [];
      var nodeMap = {};
      var edges = [];
      function cleanLabel(raw) {
        return raw.replace(/^[\[\(\{<"]+|[\]\)\}>"]+$/g, '').trim();
      }
      function parseNodeToken(tok) {
        var m = tok.trim().match(/^([A-Za-z0-9_.\-\*]+)(?:\s*(\[.*\]|\(.*\)|\{.*\}))?$/);
        if (!m) {
          var fallbackId = tok.trim().replace(/[^A-Za-z0-9_]/g, '_');
          return { id: fallbackId || ('n' + nodes.length), label: tok.trim(), shape: 'rect' };
        }
        var id = m[1] === '[*]' ? 'START_END' : m[1];
        var bracket = m[2] || '';
        var shape = bracket.indexOf('{') === 0 ? 'diamond' : (bracket.indexOf('(') === 0 ? 'round' : 'rect');
        var label = bracket ? cleanLabel(bracket) : id;
        return { id: id, label: label, shape: shape };
      }
      function ensureNode(tok) {
        var info = parseNodeToken(tok);
        if (!nodeMap[info.id]) {
          nodeMap[info.id] = { id: info.id, label: info.label, shape: info.shape, rank: 0, order: nodes.length };
          nodes.push(nodeMap[info.id]);
        } else if (tok.indexOf('[') !== -1 || tok.indexOf('(') !== -1 || tok.indexOf('{') !== -1) {
          nodeMap[info.id].label = info.label;
          nodeMap[info.id].shape = info.shape;
        }
        return nodeMap[info.id];
      }

      for (var j = 1; j < lines.length; j++) {
        var line = lines[j];
        if (/^(subgraph|end|style|classDef|class|click)\b/i.test(line)) continue;
        var em = line.match(/^(.+?)\s*(-->|--o|--x|-.->|==>|---|--)\s*(?:\|([^|]*)\|\s*)?(.+)$/);
        if (em) {
          var fromN = ensureNode(em[1]);
          var toN = ensureNode(em[4]);
          edges.push({ from: fromN.id, to: toN.id, label: (em[3] || '').trim(), dashed: em[2].indexOf('.') !== -1 });
        } else if (/^[A-Za-z0-9_]+[\[\(\{]/.test(line)) {
          ensureNode(line);
        }
      }
      if (!nodes.length) return false;
      for (var pass = 0; pass < nodes.length; pass++) {
        edges.forEach(function(e) {
          var f = nodeMap[e.from], t = nodeMap[e.to];
          if (f && t && t.rank <= f.rank) t.rank = f.rank + 1;
        });
      }
      var ranks = {};
      var maxRank = 0, maxLane = 0;
      nodes.forEach(function(n) {
        ranks[n.rank] = ranks[n.rank] || [];
        n.lane = ranks[n.rank].length;
        ranks[n.rank].push(n);
        if (n.rank > maxRank) maxRank = n.rank;
        if (n.lane > maxLane) maxLane = n.lane;
      });
      var boxW = 128, boxH = 38, gapX = 46, gapY = 44;
      var totalW = isLR ? (24 + (maxRank + 1) * (boxW + gapX)) : Math.max(300, 24 + (maxLane + 1) * (boxW + 24));
      var totalH = isLR ? Math.max(120, 24 + (maxLane + 1) * (boxH + 24)) : (24 + (maxRank + 1) * (boxH + gapY));
      var svg2 = el('svg', { viewBox: '0 0 ' + totalW + ' ' + totalH, style: 'width:100%;height:auto;max-width:100%;display:block;' });
      var defs2 = el('defs');
      var mk2 = el('marker', { id: 'f-arr', markerWidth: '8', markerHeight: '8', refX: '7', refY: '4', orient: 'auto' });
      mk2.appendChild(el('path', { d: 'M0,1 L8,4 L0,7 z', fill: '$edgeStroke' }));
      defs2.appendChild(mk2);
      svg2.appendChild(defs2);

      nodes.forEach(function(n) {
        if (isLR) {
          n.x = 16 + n.rank * (boxW + gapX);
          n.y = 16 + n.lane * (boxH + 24);
        } else {
          n.x = 16 + n.lane * (boxW + 24);
          n.y = 16 + n.rank * (boxH + gapY);
        }
      });

      edges.forEach(function(e) {
        var f = nodeMap[e.from], t = nodeMap[e.to];
        if (!f || !t) return;
        var sx = isLR ? f.x + boxW : f.x + boxW / 2;
        var sy = isLR ? f.y + boxH / 2 : f.y + boxH;
        var tx = isLR ? t.x : t.x + boxW / 2;
        var ty = isLR ? t.y + boxH / 2 : t.y;
        svg2.appendChild(el('line', {
          x1: sx, y1: sy, x2: tx, y2: ty,
          stroke: '$edgeStroke', 'stroke-width': 1.5,
          'stroke-dasharray': e.dashed ? '4,3' : '',
          'marker-end': 'url(#f-arr)'
        }));
        if (e.label) {
          svg2.appendChild(el('rect', { x: (sx + tx) / 2 - 26, y: (sy + ty) / 2 - 9, width: 52, height: 16, rx: 4, fill: '$labelBg' }));
          svg2.appendChild(el('text', { x: (sx + tx) / 2, y: (sy + ty) / 2 + 3, 'text-anchor': 'middle', fill: '$accent', 'font-size': 9.5 }, e.label.slice(0, 14)));
        }
      });

      nodes.forEach(function(n) {
        if (n.shape === 'diamond') {
          var cx = n.x + boxW / 2, cy = n.y + boxH / 2;
          var pts = cx + ',' + n.y + ' ' + (n.x + boxW) + ',' + cy + ' ' + cx + ',' + (n.y + boxH) + ' ' + n.x + ',' + cy;
          svg2.appendChild(el('polygon', { points: pts, fill: '$nodeBg', stroke: '$nodeStroke', 'stroke-width': 1.5 }));
        } else {
          svg2.appendChild(el('rect', { x: n.x, y: n.y, width: boxW, height: boxH, rx: n.shape === 'round' ? 18 : 7, fill: '$nodeBg', stroke: '$nodeStroke', 'stroke-width': 1.5 }));
        }
        svg2.appendChild(el('text', { x: n.x + boxW / 2, y: n.y + boxH / 2 + 4, 'text-anchor': 'middle', fill: '$textColor', 'font-size': 11, 'font-weight': '600' }, n.label.slice(0, 18)));
      });
      container.innerHTML = '';
      container.appendChild(svg2);
      return true;
    }
    return false;
  } catch (err) {
    return false;
  }
};
</script>
        """.trimIndent()
    }
}
