CREATE TABLE v2_annotations AS
SELECT s.annotation_id,s.item_id,s.rater_id,m.target_category AS category,
       'v2' AS instruction_version,s.category AS original_category,
       s.instruction_version AS original_instruction_version
FROM source_annotations s JOIN category_map m ON s.category=m.source_category;
CREATE TABLE v3_resolved AS
SELECT annotation_id,item_id,rater_id,category,'v3' AS instruction_version,
       original_category,original_instruction_version
FROM v2_annotations WHERE category='application';
CREATE TABLE v3_pending AS
SELECT annotation_id,item_id,rater_id,category AS source_category,
       original_category,original_instruction_version,
       'hardware_vs_configuration_cause' AS required_new_fact,
       'NEEDS_RELABELING' AS status
FROM v2_annotations WHERE category='infrastructure';
