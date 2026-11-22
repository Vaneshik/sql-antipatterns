import json,pathlib,hashlib,collections,platform,time
import duckdb,pyarrow as pa,pyarrow.dataset as ds
P=pathlib.Path(__file__).resolve().parent
c=json.loads((P/'contract.json').read_text())
assert hashlib.sha256((P/'contract.json').read_bytes()).hexdigest()==(P/'contract-before-run.sha256').read_text().split()[0]
assert not (P/'dataset').exists(), 'Refuse overwrite existing output'
names=[x[0] for x in c['schema']]; types=[pa.int64(),pa.string(),pa.string(),pa.int64(),pa.float64(),pa.string()]
schema=pa.schema(list(zip(names,types)))
t=pa.Table.from_arrays([pa.array([r[i] for r in c['rows']],type=ty) for i,ty in enumerate(types)],schema=schema)
# Durable original snapshot is separate from prepared multi-file dataset.
import pyarrow.parquet as pq
pq.write_table(t,P/'snapshot.parquet',compression='NONE')
files=[];fmt=ds.ParquetFileFormat()
ds.write_dataset(ds.dataset(P/'snapshot.parquet',format='parquet'),P/'dataset',format=fmt,file_options=fmt.make_write_options(compression='zstd'),partitioning=ds.partitioning(pa.schema([('region',pa.string())]),flavor='hive'),max_rows_per_file=3,max_rows_per_group=3,existing_data_behavior='error',file_visitor=lambda f:files.append(str(pathlib.Path(f.path).relative_to(P))))
restored=ds.dataset(P/'dataset',format='parquet',partitioning=ds.partitioning(pa.schema([('region',pa.string())]),flavor='hive')).to_table().select(names)
assert restored.schema==schema,(restored.schema,schema)
canon=lambda r:json.dumps(r,sort_keys=True,separators=(',',':'))
assert collections.Counter(canon([r[n] for n in names]) for r in restored.to_pylist())==collections.Counter(map(canon,c['rows']))
con=duckdb.connect(':memory:')
con.read_parquet(str(P/'dataset/**/*.parquet'), hive_partitioning=True).create_view('facts')
con.execute('CREATE TABLE rates(category VARCHAR, rate BIGINT)');con.executemany('INSERT INTO rates VALUES (?,?)',c['dimension'])
queries={
'region_aggregate':'SELECT region,count(*),sum(amount),count(value) FROM facts GROUP BY region ORDER BY region',
'day_aggregate':'SELECT day,count(*),sum(amount) FROM facts GROUP BY day ORDER BY day',
'filtered':"SELECT id,region,amount FROM facts WHERE day >= '2026-01-02' AND amount >= 15 ORDER BY id",
'joined':'SELECT region,sum(amount*rate) FROM facts JOIN rates USING(category) GROUP BY region ORDER BY region',
'null_counts':'SELECT count(*) FILTER (WHERE amount IS NULL),count(*) FILTER (WHERE value IS NULL),count(*) FILTER (WHERE category IS NULL) FROM facts'}
observed={k:[list(r) for r in con.execute(q).fetchall()] for k,q in queries.items()}
observed['row_count']=con.execute('SELECT count(*) FROM facts').fetchone()[0]
observed['duplicate_id1_count']=con.execute('SELECT count(*) FROM facts WHERE id=1').fetchone()[0]
checks={k:observed[k]==v for k,v in c['expected'].items()}
result={'versions':{'python':platform.python_version(),'duckdb':duckdb.__version__,'pyarrow':pa.__version__},'contract_sha256':hashlib.sha256((P/'contract.json').read_bytes()).hexdigest(),'files':sorted(files),'restored_schema':str(restored.schema),'arrow_bag_equal':True,'observed':observed,'checks':checks,'queries':queries,'all_passed':all(checks.values()),'claim':'Executed authored native dataset preparation and consumer correctness only; no performance comparison.'}
(P/'results.json').write_text(json.dumps(result,indent=2)+'\n'); con.close(); print(json.dumps(result,indent=2));assert all(checks.values())
