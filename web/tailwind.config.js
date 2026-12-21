// Neumorphic theme: every surface is the same warm tone and depth comes from a light and a dark
// shadow. The tones are CSS variables in globals.css, so bills can stay on white paper.
const tone = (name) => `rgb(var(--neu-${name}) / <alpha-value>)`;
const raised = (d, blur) =>
  `${d}px ${d}px ${blur}px rgb(var(--neu-dark) / 0.75), -${d}px -${d}px ${blur}px rgb(var(--neu-light) / 0.9)`;
const pressed = (d, blur) =>
  `inset ${d}px ${d}px ${blur}px rgb(var(--neu-dark) / 0.7), inset -${d}px -${d}px ${blur}px rgb(var(--neu-light) / 0.9)`;
// Dialogs float over a dark backdrop, where a light shadow would look like a glow.
const floating =
  "0 24px 48px rgb(60 38 20 / 0.35), inset 1px 1px 2px rgb(var(--neu-light) / 0.9)";

const neutralBackground = {
  50: tone("sunken"),
  100: tone("sunken"),
  200: tone("track"),
};
const neutralBorder = {
  100: tone("line"),
  200: tone("line"),
  300: tone("line-strong"),
};
// Darker than Tailwind's 400/500 so small text keeps 4.5:1 on the tinted surface.
const neutralText = { 400: "#655d55", 500: "#5a524b" };

/** @type {import('tailwindcss').Config} */
module.exports = {
  content: [
    './src/pages/**/*.{js,ts,jsx,tsx,mdx}',
    './src/components/**/*.{js,ts,jsx,tsx,mdx}',
    './src/app/**/*.{js,ts,jsx,tsx,mdx}',
  ],
  theme: {
    extend: {
      colors: {
        // Balaji orange (Android BrandOrange #FF6B00 is 500). 600 and darker are deepened so
        // white button text stays readable.
        primary: {
          50: "#fff4ec",
          100: "#ffe9d9",
          200: "#ffd0ad",
          300: "#ffb076",
          400: "#ff8c3a",
          500: "#ff6b00",
          600: "#c94f00",
          700: "#a84200",
          800: "#823400",
          900: "#5c2500",
        },
      },
      backgroundColor: {
        white: tone("surface"),
        slate: neutralBackground,
        gray: neutralBackground,
        // Solid status buttons carry white text.
        green: { 500: "#15803d", 600: "#166534" },
        yellow: { 500: "#a16207", 600: "#854d0e" },
        blue: { 500: "#2563eb", 600: "#1d4ed8" },
      },
      borderColor: { slate: neutralBorder, gray: neutralBorder },
      placeholderColor: { slate: neutralText, gray: neutralText },
      textColor: {
        slate: neutralText,
        gray: neutralText,
        primary: { 500: "#c94f00", 600: "#a03f00", 700: "#8f3800" },
        red: { 500: "#dc2626", 600: "#b91c1c", 700: "#991b1b" },
        rose: { 500: "#e11d48", 600: "#be123c", 700: "#9f1239" },
        green: { 600: "#166534", 700: "#166534" },
        amber: { 600: "#92400e", 700: "#92400e" },
        yellow: { 600: "#854d0e" },
        blue: { 600: "#1d4ed8" },
        purple: { 600: "#7e22ce" },
        orange: { 700: "#9a3412" },
      },
      boxShadow: {
        xs: raised(2, 5),
        sm: raised(4, 9),
        DEFAULT: raised(4, 9),
        md: raised(6, 13),
        lg: raised(9, 20),
        xl: floating,
        "2xl": floating,
        inner: pressed(3, 7),
      },
    },
  },
  plugins: [],
};
