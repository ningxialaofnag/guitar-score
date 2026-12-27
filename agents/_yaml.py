#!/usr/bin/env python3
"""极小的 YAML 子集解析器（只用标准库）。

本仓库的 agents/*.yaml 只用下面这套写法，故意保持窄：
  key: 值            字符串/数字/布尔
  key: [a, b, c]     行内列表（元素可带引号，逗号在引号内不切分）
  key:
    - 标量
    - k: v           列表里放字典
  注释：整行以 # 开头

为什么不用 PyYAML：本机两个 python 都没装它，而这份骨架要在
「什么都没有的干净机器」上也能跑起来。遇到不认识的写法直接报错，
不猜——宁可让人改文件，也不要静默解析错。
"""
import json
import re

_KEY = re.compile(r"^(\s*)([A-Za-z_][\w.-]*):(?:\s+(.*))?$")
_ITEM = re.compile(r"^(\s*)-(?:\s+(.*))?$")


class YamlError(ValueError):
    pass


def _scalar(text):
    text = text.strip()
    if not text:
        return None
    if (text[0] == text[-1]) and text[0] in "\"'" and len(text) >= 2:
        body = text[1:-1]
        return json.loads(text) if text[0] == '"' else body
    if text in ("true", "false"):
        return text == "true"
    if text in ("null", "~", "—"):
        return text
    if re.fullmatch(r"-?\d+", text):
        return int(text)
    if re.fullmatch(r"-?\d+\.\d+", text):
        return float(text)
    return text


def _split_inline(text):
    assert text.startswith("[") and text.endswith("]"), text
    body = text[1:-1].strip()
    if not body:
        return []
    out, buf, quote = [], "", None
    for ch in body:
        if quote:
            buf += ch
            if ch == quote:
                quote = None
        elif ch in "\"'":
            quote = ch
            buf += ch
        elif ch == ",":
            out.append(_scalar(buf))
            buf = ""
        else:
            buf += ch
    if buf.strip():
        out.append(_scalar(buf))
    return out


def _parse_block(lines, i, indent):
    """返回 (值, 下一行号)。"""
    if i >= len(lines):
        return None, i
    first = lines[i]
    m_item = _ITEM.match(first)
    if m_item and len(m_item.group(1)) == indent:
        items = []
        while i < len(lines):
            m = _ITEM.match(lines[i])
            if not m or len(m.group(1)) != indent:
                break
            rest = (m.group(2) or "").strip()
            if not rest:
                val, i = _parse_block(lines, i + 1, indent + 2)
                items.append(val)
                continue
            mk = _KEY.match(rest)
            if mk:
                # 列表里的字典：- key: value（后续同级键缩进 +2）
                sub_indent = indent + 2
                kv = {}
                j = i + 1
                key, inline = mk.group(2), mk.group(3)
                if inline is None or not inline.strip():
                    val, j = _parse_block(lines, j, sub_indent + 2)
                else:
                    val = _split_inline(inline) if inline.strip().startswith("[") else _scalar(inline)
                kv[key] = val
                while j < len(lines):
                    m2 = _KEY.match(lines[j])
                    if not m2 or len(m2.group(1)) != sub_indent:
                        break
                    k2, v2 = m2.group(2), m2.group(3)
                    j += 1
                    if v2 is None or not v2.strip():
                        val2, j = _parse_block(lines, j, sub_indent + 2)
                    else:
                        val2 = _split_inline(v2) if v2.strip().startswith("[") else _scalar(v2)
                    kv[k2] = val2
                items.append(kv)
                i = j
                continue
            items.append(_scalar(rest))
            i += 1
        return items, i

    m = _KEY.match(first)
    if m and len(m.group(1)) == indent:
        obj = {}
        while i < len(lines):
            m = _KEY.match(lines[i])
            if not m or len(m.group(1)) != indent:
                break
            key, rest = m.group(2), m.group(3)
            i += 1
            if rest is not None and rest.strip():
                obj[key] = _split_inline(rest) if rest.strip().startswith("[") else _scalar(rest)
            else:
                val, i = _parse_block(lines, i, indent + 2)
                obj[key] = val
        return obj, i

    return _scalar(first), i + 1


def load(path):
    raw = []
    with open(path, encoding="utf-8") as f:
        for lineno, line in enumerate(f, 1):
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            if "\t" in line[: len(line) - len(line.lstrip())]:
                raise YamlError(f"{path}:{lineno} 缩进里有 tab，改空格")
            raw.append(line.rstrip("\n"))
    val, i = _parse_block(raw, 0, 0)
    if i != len(raw):
        raise YamlError(f"{path}: 第 {i + 1} 行没能归入任何块（缩进或写法不对）")
    return val


if __name__ == "__main__":
    import sys

    print(json.dumps(load(sys.argv[1]), ensure_ascii=False, indent=2))
