PYTHON ?= python
.PHONY: all clean
all: report.md
eligible.json: sales.csv policy.json stage.py
	$(PYTHON) stage.py eligible
units.json: eligible.json stage.py
	$(PYTHON) stage.py units
revenue.json: eligible.json rates.json stage.py
	$(PYTHON) stage.py revenue
figure.svg: units.json stage.py
	$(PYTHON) stage.py figure
table.csv: units.json revenue.json stage.py
	$(PYTHON) stage.py table
report.md: table.csv figure.svg claim.txt stage.py
	$(PYTHON) stage.py report
clean:
	rm -f eligible.json units.json revenue.json figure.svg table.csv report.md
