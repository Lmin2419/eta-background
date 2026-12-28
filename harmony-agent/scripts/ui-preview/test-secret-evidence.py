"""Reports conceal synthetic key values without altering the UI tree used by assertions."""
import json
from pathlib import Path
import tempfile
import unittest
import uuid

from uitest import Preview


class SecretEvidenceTest(unittest.TestCase):
    def test_empty_and_filled_password_fields_remain_distinct_and_only_the_report_is_masked(self):
        with tempfile.TemporaryDirectory() as report:
            preview=Preview('.', 'pages/PangSecureProfilePreview', report)
            self.addCleanup(preview.image_lease.close)
            value=uuid.uuid4().hex
            preview.tree={'$type':'Column','$children':[
                {'$type':'Text','$rect':'1,1,90,36','$attrs':{'id':'title','content':'Editor'}},
                {'$type':'TextInput','$rect':'1,41,90,36','$attrs':{'id':'provider-api-key','text':value,
                    'accessibilityText':value,'label':value,'value':value,'content':value},
                 '$children':[{'$type':'Text','$rect':'1,41,90,36','$attrs':{'content':value}}]},
                {'$type':'TextInput','$rect':'1,81,90,36','$attrs':{'id':'provider-api-key','text':''}}]}
            before=json.dumps(preview.tree)
            preview.screenshot('masked')
            observed=Path(report,'masked-tree.json').read_text()
            self.assertFalse(value in observed)
            self.assertFalse(value in ''.join(preview.elements()))
            self.assertIn('Editor',observed)
            self.assertIn('••••',observed)
            self.assertTrue(before==json.dumps(preview.tree))
            self.assertTrue(preview.find({'id':'provider-api-key','text':value}) is not None)
            self.assertTrue(preview.find({'id':'provider-api-key','text':''}) is not None)


if __name__=='__main__':
    unittest.main()
