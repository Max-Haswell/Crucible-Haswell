import unittest

from generate_config_reference import (
    extract_config_entries,
    load_comment_translations,
    render_reference,
)


class ConfigReferenceGeneratorTests(unittest.TestCase):
    def test_extracts_multiline_annotations_and_field_defaults(self):
        source = r'''
            class HaswellCoreConfigs {
                // @Comment("ignore this annotation")
                @Comments({"The closing parenthesis ) and semicolon ; stay in text.",
                    "Quoted \"value\" and comma, still one string."})
                public List<String> haswell_example = Arrays.asList("a,b", "c");

                @Path("custom.path")
                @Comment("A single description.")
                private int custom_value = -1;

                private String ignored = "@Comment(\"not an annotation\")";
            }
        '''

        entries = extract_config_entries(source)

        self.assertEqual(len(entries), 2)
        self.assertEqual(entries[0].field, "haswell_example")
        self.assertEqual(entries[0].key, "haswell.example")
        self.assertEqual(entries[0].type_name, "List<String>")
        self.assertEqual(entries[0].default, 'Arrays.asList("a,b", "c")')
        self.assertEqual(
            entries[0].comments,
            (
                "The closing parenthesis ) and semicolon ; stay in text.",
                'Quoted "value" and comma, still one string.',
            ),
        )
        self.assertEqual(entries[1].key, "custom.path")
        self.assertEqual(entries[1].default, "-1")

    def test_reads_properties_escapes_and_translation_pairs(self):
        catalog = r'''comment.1.src = first\=line\nsecond line
comment.1.ru = первая\=строка\nвторая строка
'''

        translations = load_comment_translations(catalog)

        self.assertEqual(translations["first=line\nsecond line"], "первая=строка\nвторая строка")

    def test_reference_requires_russian_for_every_annotation_line(self):
        entry = extract_config_entries(
            'class C { @Comment("Missing translation") public boolean test_value = false; }'
        )[0]

        with self.assertRaisesRegex(ValueError, "missing Russian translations"):
            render_reference([entry], {})

    def test_table_escapes_markdown_delimiters(self):
        entry = extract_config_entries(
            'class C { @Comment("Use a_b | c and <value>") public String test_value = "x|y"; }'
        )[0]
        rendered = render_reference(
            [entry], {"Use a_b | c and <value>": "Использовать a_b | c и <value>"}
        )

        self.assertIn("a\\_b &#124; c and &lt;value&gt;", rendered)
        self.assertIn("`\"x\\|y\"`", rendered)


if __name__ == "__main__":
    unittest.main()
