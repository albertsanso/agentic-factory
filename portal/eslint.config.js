import js from '@eslint/js';
import a11y from 'eslint-plugin-jsx-a11y';
import hooks from 'eslint-plugin-react-hooks';
import typescript from 'typescript-eslint';

const markup =
  'What agents and repositories say is shown as text only: React must escape it. See AGENTS.md.';

export default typescript.config(
  { ignores: ['dist'] },
  js.configs.recommended,
  typescript.configs.strict,
  hooks.configs.flat['recommended-latest'],
  a11y.flatConfigs.strict,
  {
    files: ['**/*.{ts,tsx}'],
    rules: {
      'no-restricted-syntax': [
        'error',
        { selector: "JSXAttribute[name.name='dangerouslySetInnerHTML']", message: markup },
        { selector: "Property[key.name='dangerouslySetInnerHTML']", message: markup },
        {
          selector: "MemberExpression[property.name=/^(innerHTML|outerHTML|insertAdjacentHTML)$/]",
          message: markup,
        },
      ],
      'no-restricted-globals': [
        'error',
        { name: 'localStorage', message: 'The browser keeps nothing for the portal but its cookie.' },
        { name: 'sessionStorage', message: 'The browser keeps nothing for the portal but its cookie.' },
      ],
    },
  },
  {
    files: ['src/test/**', '**/*.test.{ts,tsx}'],
    rules: { 'no-restricted-syntax': 'off', 'no-restricted-globals': 'off' },
  },
);
