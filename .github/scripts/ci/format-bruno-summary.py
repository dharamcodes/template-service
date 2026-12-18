#!/usr/bin/env python3
"""
Stream filter and formatter for Bruno CLI output.
Colorizes test suites, requests, assertions, and the '📊 Execution Summary'
ASCII table with vibrant ANSI colors.
"""

import os
import re
import sys

RESET = '\033[0m'
BOLD = '\033[1m'
DIM = '\033[2m'
CYAN = '\033[1;36m'
BLUE = '\033[1;34m'
YELLOW = '\033[1;33m'
GREEN = '\033[1;32m'
LIGHT_GREEN = '\033[32m'
RED = '\033[1;31m'
MAGENTA = '\033[1;35m'
WHITE = '\033[1;37m'
GRAY = '\033[90m'

def colorize_line(line):
    clean = line.rstrip('\r\n')
    
    # 1. Execution Summary Table
    if '📊 Execution Summary' in clean:
        return f"{MAGENTA}📊 {BOLD}Execution Summary{RESET}"
    
    if any(c in clean for c in '┌┬┐├┼┤└┴┘─'):
        return f"{CYAN}{clean}{RESET}"
        
    if 'Metric' in clean and 'Result' in clean:
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Metric', f"{YELLOW}{BOLD}Metric{RESET}")
        l = l.replace('Result', f"{YELLOW}{BOLD}Result{RESET}")
        return l
        
    if 'Status' in clean and ('PASS' in clean or 'FAIL' in clean):
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Status', f"{WHITE}{BOLD}Status{RESET}")
        if 'PASS' in l:
            l = l.replace('✓ PASS', f"{GREEN}{BOLD}✓ PASS{RESET}")
        else:
            l = l.replace('✕ FAIL', f"{RED}{BOLD}✕ FAIL{RESET}").replace('FAIL', f"{RED}{BOLD}FAIL{RESET}")
        return l
        
    if 'Requests' in clean and ('Passed' in clean or 'Failed' in clean):
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Requests', f"{WHITE}{BOLD}Requests{RESET}")
        def repl(m):
            total, inner = m.group(1), m.group(2)
            if 'Failed' in inner:
                return f"{WHITE}{total}{RESET} ({RED}{BOLD}{inner}{RESET})"
            return f"{WHITE}{total}{RESET} ({GREEN}{BOLD}{inner}{RESET})"
        return re.sub(r'(\d+)\s*\(([^)]+)\)', repl, l)
        
    if 'Tests' in clean and '/' in clean and '│' in clean:
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Tests', f"{WHITE}{BOLD}Tests{RESET}")
        m = re.search(r'(\d+/\d+)', l)
        if m:
            l = l.replace(m.group(1), f"{GREEN}{BOLD}{m.group(1)}{RESET}")
        return l
        
    if 'Assertions' in clean and '/' in clean and '│' in clean:
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Assertions', f"{WHITE}{BOLD}Assertions{RESET}")
        m = re.search(r'(\d+/\d+)', l)
        if m:
            l = l.replace(m.group(1), f"{GREEN}{BOLD}{m.group(1)}{RESET}")
        return l
        
    if 'Duration (ms)' in clean:
        l = clean.replace('│', f"{CYAN}│{RESET}")
        l = l.replace('Duration (ms)', f"{WHITE}{BOLD}Duration (ms){RESET}")
        parts = clean.split('│')
        if len(parts) >= 3:
            m = re.search(r'(\d+)', parts[2])
            if m:
                num = m.group(1)
                l = l.replace(num, f"{YELLOW}{BOLD}{num}{RESET}")
        return l

    # 2. Section Headers: Tests, Assertions
    stripped = clean.strip()
    if stripped in ('Tests', 'Assertions'):
        indent = clean[:len(clean) - len(stripped)]
        return f"{indent}{BLUE}{BOLD}{stripped}{RESET}"
        
    # 3. Passed Assertion / Test (✓ ...)
    if '✓' in clean:
        m = re.match(r'^(\s*)✓(\s+)(.*)$', clean)
        if m:
            indent, sp, text = m.group(1), m.group(2), m.group(3)
            return f"{indent}{GREEN}{BOLD}✓{RESET}{sp}{LIGHT_GREEN}{text}{RESET}"

    # 4. Failed Assertion / Test (✕ ...)
    if any(mark in clean for mark in ('✕', '✗')):
        m = re.match(r'^(\s*)[✕✗](\s+)(.*)$', clean)
        if m:
            indent, sp, text = m.group(1), m.group(2), m.group(3)
            return f"{indent}{RED}{BOLD}✕{RESET}{sp}{RED}{BOLD}{text}{RESET}"

    # 5. Request Line: path/to/file (STATUS ) - DURATION ms
    req_match = re.match(r'^(\s*)([^\s()]+\/[^\s()]+)\s+\(([^)]+)\)\s*-\s*(\d+\s*ms)(.*)$', clean)
    if req_match:
        indent, path, status_raw, duration, trailing = req_match.groups()
        code_match = re.search(r'\d+', status_raw)
        if code_match:
            st_num = int(code_match.group(0))
            if 200 <= st_num < 300:
                st_color = GREEN
            elif 300 <= st_num < 400:
                st_color = CYAN
            elif 400 <= st_num < 500:
                st_color = YELLOW
            else:
                st_color = RED
        else:
            st_color = WHITE
        return f"{indent}{CYAN}{BOLD}{path}{RESET} ({st_color}{BOLD}{status_raw}{RESET}) - {GRAY}{duration}{RESET}{trailing}"

    return clean

def main():
    if len(sys.argv) > 1 and os.path.isfile(sys.argv[1]):
        with open(sys.argv[1], 'r', encoding='utf-8', errors='replace') as f:
            for line in f:
                print(colorize_line(line))
    else:
        for line in sys.stdin:
            print(colorize_line(line))

if __name__ == '__main__':
    main()
