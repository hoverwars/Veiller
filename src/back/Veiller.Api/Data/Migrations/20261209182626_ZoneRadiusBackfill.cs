using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Veiller.Api.Data.Migrations
{
    /// <inheritdoc />
    public partial class ZoneRadiusBackfill : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // The column was added with a default of 0: existing circles had a zone radius of 0 m (always "outside").
            migrationBuilder.Sql("UPDATE circles SET \"ZoneRadiusMeters\" = 500 WHERE \"ZoneRadiusMeters\" < 100;");

        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {

        }
    }
}
