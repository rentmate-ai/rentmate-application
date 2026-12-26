export const env = {
  apiBaseUrl: process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080",
  aiServiceUrl: process.env.NEXT_PUBLIC_AI_SERVICE_URL ?? "http://localhost:8000",
  defaultCountry: "IN",
  defaultCurrency: "INR",
};
